package esa.csts.client;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import esa.egos.csts.api.diagnostics.PeerAbortDiagnostics;
import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.enumerations.OperationResult;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.enumerations.ProcedureRole;
import esa.egos.csts.api.exceptions.ApiException;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.operations.IAcknowledgedOperation;
import esa.egos.csts.api.operations.IBind;
import esa.egos.csts.api.operations.IConfirmedOperation;
import esa.egos.csts.api.operations.IExecuteDirective;
import esa.egos.csts.api.operations.IGet;
import esa.egos.csts.api.operations.INotify;
import esa.egos.csts.api.operations.IOperation;
import esa.egos.csts.api.operations.IPeerAbort;
import esa.egos.csts.api.operations.IReturnBuffer;
import esa.egos.csts.api.operations.IStart;
import esa.egos.csts.api.operations.ITransferData;
import esa.egos.csts.api.parameters.impl.ListOfParameters;
import esa.egos.csts.api.parameters.impl.QualifiedParameter;
import esa.egos.csts.api.procedures.IProcedure;
import esa.egos.csts.api.procedures.impl.ProcedureInstanceIdentifier;
import esa.egos.csts.api.procedures.informationquery.InformationQueryUser;
import esa.egos.csts.api.serviceinstance.IServiceInform;
import esa.egos.csts.api.serviceinstance.IServiceInstance;
import esa.egos.csts.api.serviceinstance.impl.ServiceInstanceIdentifier;
import esa.egos.csts.app.si.SiConfig;

/**
 * A service instance of the user side: the association, the Information Query procedure and the
 * notifications every service has. Operations return futures that complete with the provider's
 * positive return and fail with {@link CstsException} on a rejection, when this side refuses to
 * send them, or when the association ends first.
 * <p>
 * Threads: listeners are called on the API's receiving thread, in the order the provider sent; a
 * listener that blocks holds up the delivery of everything after it. Futures complete on that
 * thread too, so dependent actions should use the {@code ...Async} methods of
 * {@link CompletableFuture} if they block. Operations may be invoked from any thread.
 * <p>
 * Values stay the API's own types ({@link ListOfParameters}, {@link QualifiedParameter},
 * {@code Name}, {@code Label}); {@link #unwrap()} gives the API's service instance for what this
 * class does not cover.
 */
public abstract sealed class CstsServiceUser implements AutoCloseable
    permits MonitoredDataUser, TrackingDataUser, ForwardFrameUser
{
    private static final Logger LOG = System.getLogger("esa.csts.client");

    private final CstsUser owner;

    private final InstanceConfig config;

    private final IServiceInstance si;

    /** The procedures the service added; not changed after the configuration. */
    private final List<IProcedure> procedures = new ArrayList<>();

    /** The confirmed operations sent and not yet returned, by invoke identifier. */
    private final Map<Integer, Pending<?>> pending = new ConcurrentHashMap<>();

    /** The BIND or UNBIND waiting for its return. */
    private volatile Pending<?> association;

    /** The operation the current thread is about to invoke, until the API assigned its invoke identifier. */
    private final ThreadLocal<Invocation> invoking = new ThreadLocal<>();

    private final AtomicBoolean closed = new AtomicBoolean();

    private volatile Consumer<? super AssociationEvent> associationListener = event -> {
    };

    private volatile Consumer<? super Notification> notificationListener = notification -> {
    };

    private record Pending<T>(OperationType type, CompletableFuture<T> future, Function<IConfirmedOperation, T> result)
    {
        void fail(CstsException e)
        {
            this.future.completeExceptionally(e);
        }
    }

    private static final class Invocation
    {
        final Pending<?> pending;

        Integer invokeId;

        Invocation(Pending<?> pending)
        {
            this.pending = pending;
        }
    }

    /** What the API calls; kept apart so the public type does not expose the interface. */
    private final IServiceInform inform = new IServiceInform()
    {
        @Override
        public void informOpInvoked(IOperation operation)
        {
            Invocation invocation = CstsServiceUser.this.invoking.get();
            if (invocation != null && invocation.invokeId == null && operation.isConfirmed()
                && operation.getType() == invocation.pending.type())
            {
                invocation.invokeId = operation.getInvokeIdentifier();
                CstsServiceUser.this.pending.put(invocation.invokeId, invocation.pending);
            }
        }

        @Override
        public void informOpInvocation(IOperation operation)
        {
            invoked(operation);
        }

        @Override
        public void informOpAcknowledgement(IAcknowledgedOperation operation)
        {
            if (operation.getResult() == OperationResult.NEGATIVE)
            {
                Pending<?> waiting = CstsServiceUser.this.pending.remove(operation.getInvokeIdentifier());
                if (waiting != null)
                {
                    waiting.fail(rejection(operation));
                }
            }
        }

        @Override
        public void informOpReturn(IConfirmedOperation operation)
        {
            returned(operation);
        }

        @Override
        public void protocolAbort()
        {
            associationEnded(new AssociationEvent(AssociationEvent.Kind.PROTOCOL_ABORT, PeerAbortDiagnostics.INVALID),
                             "protocol abort");
        }
    };

    /** Creates the service instance; the service adds its procedures and calls {@link #configured()}. */
    CstsServiceUser(CstsUser owner, ObjectIdentifier serviceType, InstanceConfig config)
    {
        this.owner = owner;
        this.config = config;
        ServiceInstanceIdentifier identifier = new ServiceInstanceIdentifier(config.spacecraft(), config.facility(),
                                                                             serviceType, config.instanceNumber());
        try
        {
            owner.api().verifyConfiguration(new SiConfig(config.spacecraft(), config.facility(),
                                                         config.instanceNumber(), config.peer(),
                                                         config.responderPort()));
            owner.api().verifyServiceInstance(identifier, config.version());
        }
        catch (ApiException e)
        {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
        this.si = owner.api().createServiceInstance(identifier, config.version(), this.inform);
        try
        {
            this.si.setPeerIdentifier(config.peer());
            this.si.setResponderPortIdentifier(config.responderPort());
            this.si.setReturnTimeout(Math.toIntExact(config.returnTimeout().toSeconds()));
        }
        catch (ApiException | RuntimeException e)
        {
            release();
            throw new CstsException("configuration of " + identifier, e);
        }
    }

    /** Adds a procedure to the service instance. */
    final <P extends IProcedure> P procedure(Class<P> type, ProcedureRole role, int instanceNumber) throws ApiException
    {
        P procedure = this.si.createProcedure(type, role, instanceNumber);
        this.procedures.add(procedure);
        return procedure;
    }

    /** Adds a procedure to the service instance. */
    final <P extends IProcedure> P procedure(Class<P> type, ProcedureInstanceIdentifier identifier) throws ApiException
    {
        return procedure(type, identifier.getRole(), Math.toIntExact(identifier.getInstanceNumber()));
    }

    /** The procedure of this type and identifier, or the first of this type for {@code null}. */
    final <P extends IProcedure> P find(Class<P> type, ProcedureInstanceIdentifier identifier)
    {
        if (identifier != null)
        {
            IProcedure found = this.si.getProcedure(identifier);
            if (!type.isInstance(found))
            {
                throw new IllegalArgumentException("no " + type.getSimpleName() + " " + identifier + " in "
                                                   + this.si.getServiceInstanceIdentifier());
            }
            return type.cast(found);
        }
        return this.procedures.stream().filter(type::isInstance).map(type::cast)
            .min(Comparator.comparing((P p) -> p.getProcedureInstanceIdentifier().getRole() != ProcedureRole.PRIME)
                .thenComparingLong(p -> p.getProcedureInstanceIdentifier().getInstanceNumber()))
            .orElseThrow(() -> new IllegalStateException("no " + type.getSimpleName() + " in "
                                                         + this.si.getServiceInstanceIdentifier()));
    }

    /** Completes the configuration once the service added its procedures; on failure it releases the instance. */
    final void configured()
    {
        try
        {
            this.si.configure();
        }
        catch (ApiException | RuntimeException e)
        {
            release();
            throw new CstsException("configuration of " + this.si.getServiceInstanceIdentifier(), e);
        }
        this.owner.register(this);
    }

    /** For the services' constructors: releases the instance when adding a procedure failed. */
    final CstsException configurationFailed(Exception e)
    {
        release();
        return new CstsException("configuration of " + this.si.getServiceInstanceIdentifier(), e);
    }

    public InstanceConfig config()
    {
        return this.config;
    }

    // ---------------------------------------------------------------- operations

    /** BIND; completes when the provider accepted it. */
    public CompletableFuture<Void> bind()
    {
        return associate(OperationType.BIND, () -> this.si.getAssociationControlProcedure().bind());
    }

    /** UNBIND; completes when the provider confirmed it. */
    public CompletableFuture<Void> unbind()
    {
        return associate(OperationType.UNBIND, () -> this.si.getAssociationControlProcedure().unbind());
    }

    private CompletableFuture<Void> associate(OperationType type, Supplier<CstsResult> call)
    {
        Pending<Void> waiting = new Pending<>(type, new CompletableFuture<>(), ret -> null);
        synchronized (this)
        {
            if (this.association != null)
            {
                waiting.fail(new CstsException(type.name(), this.association.type() + " still pending"));
                return waiting.future();
            }
            this.association = waiting;
        }
        CstsResult result;
        try
        {
            result = call.get();
        }
        catch (RuntimeException e)
        {
            result = CstsResult.FAILURE;
        }
        if (result != CstsResult.SUCCESS)
        {
            clearAssociation(waiting);
            waiting.fail(new CstsException(type.name(), "not sent: " + result));
        }
        return waiting.future();
    }

    private synchronized void clearAssociation(Pending<?> done)
    {
        if (this.association == done)
        {
            this.association = null;
        }
    }

    /**
     * PEER-ABORT with diagnostic 'operational requirement'; the association ends at once and pending
     * operations fail. Nothing happens without an association.
     */
    public void abort()
    {
        if (state() == InstanceState.UNBOUND)
        {
            return;
        }
        this.si.getAssociationControlProcedure().abort(PeerAbortDiagnostics.OPERATIONAL_REQUIREMENT);
        failAll("aborted by this application");
    }

    /**
     * GET of the Information Query procedure; completes with the values the provider returned.
     *
     * @param parameters the parameters, for example {@code ListOfParameters.of(name1, name2)} or a
     *        named list the provider defines with {@code ListOfParameters.of("list name")}
     */
    public CompletableFuture<List<QualifiedParameter>> query(ListOfParameters parameters)
    {
        return query(null, parameters);
    }

    /**
     * GET of this Information Query procedure.
     *
     * @param procedure the procedure, {@code null} for the first: the prime one, else the secondary one
     *        with the lowest instance number
     */
    public CompletableFuture<List<QualifiedParameter>> query(ProcedureInstanceIdentifier procedure,
                                                             ListOfParameters parameters)
    {
        Objects.requireNonNull(parameters, "parameters");
        InformationQueryUser query = find(InformationQueryUser.class, procedure);
        return invoke(OperationType.GET, () -> query.queryInformation(parameters),
                      ret -> List.copyOf(((IGet) ret).getQualifiedParameters()));
    }

    public InstanceState state()
    {
        return switch (this.si.getStatus())
        {
        case BIND_PENDING -> InstanceState.BIND_PENDING;
        case BOUND -> InstanceState.BOUND;
        case UNBIND_PENDING -> InstanceState.UNBIND_PENDING;
        default -> InstanceState.UNBOUND;
        };
    }

    /** The end of the association without UNBIND: a PEER-ABORT of the provider or a protocol abort. */
    public void onAssociationEvent(Consumer<? super AssociationEvent> listener)
    {
        this.associationListener = Objects.requireNonNull(listener);
    }

    /** The NOTIFY operations of all procedures, in the order the provider sent them. */
    public void onNotification(Consumer<? super Notification> listener)
    {
        this.notificationListener = Objects.requireNonNull(listener);
    }

    /** The API's service instance, for what this class does not cover. */
    public IServiceInstance unwrap()
    {
        return this.si;
    }

    /** Aborts the association if there is one and releases the service instance; once. */
    @Override
    public void close()
    {
        if (this.closed.compareAndSet(false, true))
        {
            abort();
            release();
            this.owner.unregister(this);
        }
    }

    // ---------------------------------------------------------------- for the services

    /**
     * Invokes a confirmed operation of a procedure: {@code call} makes the procedure send it.
     *
     * @param type the type of the operation the procedure sends
     * @param result what the future completes with, from the positive return; runs on the receiving
     *        thread, where the procedure has just decoded the return
     */
    final <T> CompletableFuture<T> invoke(OperationType type, Supplier<CstsResult> call,
                                          Function<IConfirmedOperation, T> result)
    {
        Pending<T> waiting = new Pending<>(type, new CompletableFuture<>(), result);
        Invocation invocation = new Invocation(waiting);
        this.invoking.set(invocation);
        CstsResult sent;
        try
        {
            sent = call.get();
        }
        catch (RuntimeException e)
        {
            sent = CstsResult.FAILURE;
        }
        finally
        {
            this.invoking.remove();
        }
        if (sent != CstsResult.SUCCESS)
        {
            if (invocation.invokeId != null)
            {
                this.pending.remove(invocation.invokeId);
            }
            waiting.fail(new CstsException(type.name(), "not sent: " + sent));
        }
        else if (invocation.invokeId == null)
        {
            waiting.fail(new CstsException(type.name(), "the procedure sent no " + type));
        }
        return waiting.future();
    }

    /** An invocation of the provider other than NOTIFY and PEER-ABORT; TRANSFER-DATA for the services that deliver data. */
    void transferData(ITransferData data)
    {
        LOG.log(Level.DEBUG, "TRANSFER-DATA ignored: {0}", data.getProcedureInstanceIdentifier());
    }

    /** A NOTIFY as the listener gets it; the services add what the procedure decoded from it. */
    Notification notification(INotify notify)
    {
        return Notification.of(notify, OptionalLong.empty());
    }

    /**
     * A return of the provider, before its future completes (so that actions depending on it see
     * the result): for the services' own bookkeeping.
     */
    void returning(IConfirmedOperation ret)
    {
        // nothing by default
    }

    /** The most specific diagnostic of a negative return or acknowledgement. */
    Object detail(IConfirmedOperation ret)
    {
        Object detail = null;
        if (ret instanceof IBind bind)
        {
            detail = bind.getBindDiagnostic();
        }
        else if (ret instanceof IGet get)
        {
            detail = get.getListOfParametersDiagnostics();
        }
        else if (ret instanceof IStart start)
        {
            detail = start.getStartDiagnostic();
        }
        else if (ret instanceof IExecuteDirective directive)
        {
            detail = directive.isAcknowledgement() ? directive.getExecDirAcknowledgementDiagnostic()
                : directive.getExecDirReturnDiagnostic();
        }
        return detail != null ? detail : ret.getDiagnostic();
    }

    /** Hands a listener's exception to the log instead of the API's receiving thread. */
    static <E> void deliver(Consumer<? super E> listener, E event)
    {
        try
        {
            listener.accept(event);
        }
        catch (RuntimeException e)
        {
            LOG.log(Level.WARNING, "listener failed on " + event, e);
        }
    }

    // ---------------------------------------------------------------- from the API

    private void invoked(IOperation operation)
    {
        if (operation.getType() == OperationType.RETURN_BUFFER)
        {
            for (IOperation buffered : ((IReturnBuffer) operation).getBuffer())
            {
                invoked(buffered);
            }
        }
        else if (operation.getType() == OperationType.NOTIFY)
        {
            deliver(this.notificationListener, notification((INotify) operation));
        }
        else if (operation.getType() == OperationType.TRANSFER_DATA)
        {
            transferData((ITransferData) operation);
        }
        else if (operation.getType() == OperationType.PEER_ABORT)
        {
            associationEnded(new AssociationEvent(AssociationEvent.Kind.PEER_ABORT,
                                                  ((IPeerAbort) operation).getPeerAbortDiagnostic()),
                             "PEER-ABORT of the provider");
        }
    }

    private void returned(IConfirmedOperation ret)
    {
        Pending<?> waiting;
        if (ret.getType() == OperationType.BIND || ret.getType() == OperationType.UNBIND)
        {
            waiting = this.association;
            if (waiting == null || waiting.type() != ret.getType())
            {
                LOG.log(Level.WARNING, "unexpected {0} return", ret.getType());
                return;
            }
            clearAssociation(waiting);
        }
        else
        {
            waiting = this.pending.remove(ret.getInvokeIdentifier());
            if (waiting == null)
            {
                LOG.log(Level.WARNING, "{0} return without invocation, invoke id {1}", ret.getType(),
                        ret.getInvokeIdentifier());
                return;
            }
        }
        try
        {
            returning(ret);
        }
        catch (RuntimeException e)
        {
            LOG.log(Level.WARNING, "bookkeeping of the " + ret.getType() + " return", e);
        }
        complete(waiting, ret);
    }

    private <T> void complete(Pending<T> waiting, IConfirmedOperation ret)
    {
        if (ret.getResult() == OperationResult.POSITIVE)
        {
            T value;
            try
            {
                value = waiting.result().apply(ret);
            }
            catch (RuntimeException e)
            {
                waiting.fail(new CstsException(ret.getType().name() + " return", e));
                return;
            }
            waiting.future().complete(value);
        }
        else
        {
            waiting.fail(rejection(ret));
        }
    }

    private CstsException rejection(IConfirmedOperation ret)
    {
        Object detail;
        try
        {
            detail = detail(ret);
        }
        catch (RuntimeException e)
        {
            detail = null;
        }
        return new CstsException(ret.getType().name(), detail != null ? detail.toString() : "rejected", detail);
    }

    private void associationEnded(AssociationEvent event, String reason)
    {
        failAll(reason);
        deliver(this.associationListener, event);
    }

    private void failAll(String reason)
    {
        List<Pending<?>> ended = new ArrayList<>(this.pending.values());
        this.pending.clear();
        Pending<?> associating;
        synchronized (this)
        {
            associating = this.association;
            this.association = null;
        }
        if (associating != null)
        {
            ended.add(associating);
        }
        for (Pending<?> waiting : ended)
        {
            waiting.fail(new CstsException(waiting.type().name(), reason));
        }
    }

    private void release()
    {
        try
        {
            this.owner.api().destroyServiceInstance(this.si);
        }
        catch (ApiException e)
        {
            LOG.log(Level.WARNING, "release of " + this.si.getServiceInstanceIdentifier(), e);
        }
    }
}
