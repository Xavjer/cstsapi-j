package esa.csts.client;

import java.util.Objects;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

import esa.egos.csts.api.directives.DirectiveQualifier;
import esa.egos.csts.api.enumerations.OperationResult;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.enumerations.ProcedureRole;
import esa.egos.csts.api.exceptions.ApiException;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.operations.IConfirmedOperation;
import esa.egos.csts.api.operations.INotify;
import esa.egos.csts.api.procedures.informationquery.InformationQueryUser;
import esa.egos.csts.forward.frame.procedures.ForwardFrameEvents;
import esa.egos.csts.forward.frame.procedures.FrameDiagnostic;
import esa.egos.csts.forward.frame.procedures.MasterThrowEventUser;
import esa.egos.csts.forward.frame.procedures.SequenceControlledFrameDataProcessingUser;

/**
 * Forward Frame, user side (CCSDS 922.3): telecommand transfer frames (TC, AOS or USLP) for the
 * provider to radiate, in sequence, and directives to its functional resources. Created by
 * {@link CstsUser#forwardFrame(InstanceConfig)}, with the Sequence-Controlled Frame Data Processing
 * procedure as the prime procedure, and an Information Query and a Master Throw Event procedure
 * (secondary, instance 0 each). The Buffered Frame Data Processing procedure is not part of this
 * class; {@link #unwrap()} gives the service instance for it.
 * <p>
 * The client numbers the frames itself, in the order of the calls. When the provider rejects one,
 * numbering continues from the data-unit-id it expects, so later frames already on their way are
 * rejected too ('out of sequence') and can be sent again. Processed and expired frames are
 * notifications ({@link #onNotification}); for 'processing completed' the notification carries
 * the data-unit-id of the frame ({@link Notification#dataUnitId()}).
 * <p>
 * A rejected frame fails with a {@link CstsException} whose {@link CstsException#detail()} is the
 * {@link FrameDiagnostic} (invalid GVCID, frame too short or too long) or else the
 * {@code SeqControlledDataProcDiagnostics} of the procedure (out of sequence and so on).
 */
public final class ForwardFrameUser extends CstsServiceUser
{
    private final SequenceControlledFrameDataProcessingUser frames;

    private final MasterThrowEventUser directives;

    /**
     * Serialises numbering and sending, so that frames leave in the order of their data-unit-ids.
     * Only the application's threads take it: the receiving thread holds the service instance while
     * it delivers a return, and a sending thread waits for that.
     */
    private final Object sending = new Object();

    /** The next data-unit-id; the receiving thread sets it to what the provider expects. */
    private final AtomicLong nextDataUnitId = new AtomicLong();

    /** The first data-unit-id of the last START, where a reset restarts. */
    private volatile long firstDataUnitId;

    ForwardFrameUser(CstsUser owner, InstanceConfig config)
    {
        super(owner, OIDs.forwardFrame, config);
        try
        {
            this.frames = procedure(SequenceControlledFrameDataProcessingUser.class, ProcedureRole.PRIME, 0);
            procedure(InformationQueryUser.class, ProcedureRole.SECONDARY, 0);
            this.directives = procedure(MasterThrowEventUser.class, ProcedureRole.SECONDARY, 0);
        }
        catch (ApiException | RuntimeException e)
        {
            throw configurationFailed(e);
        }
        configured();
    }

    /** START with this first data-unit-id; the provider keeps its input queue size. */
    public CompletableFuture<Void> start(long firstDataUnitId)
    {
        return start(firstDataUnitId, null);
    }

    /**
     * START with this first data-unit-id and input queue size.
     *
     * @param inputQueueSize how many frames the provider shall queue, {@code null} to keep its value
     */
    public CompletableFuture<Void> start(long firstDataUnitId, Long inputQueueSize)
    {
        if (firstDataUnitId < 0)
        {
            throw new IllegalArgumentException("firstDataUnitId " + firstDataUnitId);
        }
        synchronized (this.sending)
        {
            this.nextDataUnitId.set(firstDataUnitId);
            this.firstDataUnitId = firstDataUnitId;
            return invoke(OperationType.START, () -> this.frames.requestDataProcessing(firstDataUnitId, inputQueueSize),
                          ret -> null);
        }
    }

    public CompletableFuture<Void> stop()
    {
        return invoke(OperationType.STOP, this.frames::endDataProcessing, ret -> null);
    }

    /** PROCESS-DATA of a frame with a 'processing completed' notification; completes with its data-unit-id. */
    public CompletableFuture<Long> send(byte[] frame)
    {
        return send(frame, true);
    }

    /**
     * PROCESS-DATA of a frame; completes with its data-unit-id when the provider accepted it, not when
     * it is radiated.
     *
     * @param report whether the provider notifies when it has processed the frame
     */
    public CompletableFuture<Long> send(byte[] frame, boolean report)
    {
        Objects.requireNonNull(frame, "frame");
        byte[] copy = frame.clone();
        synchronized (this.sending)
        {
            long id = this.nextDataUnitId.getAndIncrement();
            return invoke(OperationType.CONFIRMED_PROCESS_DATA, () -> this.frames.processData(id, copy, report),
                          ret -> id);
        }
    }

    /** The data-unit-id the next {@link #send} uses. */
    public long nextDataUnitId()
    {
        return this.nextDataUnitId.get();
    }

    /**
     * The 'reset' directive of the procedure: the provider discards the frames it has not processed
     * yet and the sequence restarts at the first data-unit-id of the START.
     */
    public CompletableFuture<Void> reset()
    {
        long restart = this.firstDataUnitId;
        return invoke(OperationType.EXECUTE_DIRECTIVE, () -> this.frames.requestReset(restart), ret -> {
            this.nextDataUnitId.set(restart);
            return null;
        });
    }

    /**
     * A directive of a functional resource through the Master Throw Event procedure; completes when
     * the provider reports the action completed, fails when it refuses the directive or the action.
     *
     * @param directive the directive, for example {@code OIDs.<functional resource directive>}
     * @param qualifier the functional resource and the values of the directive
     */
    public CompletableFuture<Void> throwEvent(ObjectIdentifier directive, DirectiveQualifier qualifier)
    {
        Objects.requireNonNull(directive, "directive");
        Objects.requireNonNull(qualifier, "qualifier");
        return invoke(OperationType.EXECUTE_DIRECTIVE, () -> this.directives.requestExecution(directive, qualifier),
                      ret -> null);
    }

    /**
     * 'Processing completed' with the data-unit-id the procedure decoded from the notification, the
     * frame events of the procedure with theirs.
     */
    @Override
    Notification notification(INotify notify)
    {
        ObjectIdentifier event = notify.getEventName().getOid();
        if (OIDs.pDPdataProcessingCompleted.equals(event)
            && this.frames.getProcedureInstanceIdentifier().equals(notify.getProcedureInstanceIdentifier())
            && this.frames.getLastProcessedDataUnitId() >= 0)
        {
            return Notification.of(notify, OptionalLong.of(this.frames.getLastProcessedDataUnitId()));
        }
        if (ForwardFrameEvents.frameDiagnostic(notify) != null)
        {
            return Notification.of(notify, OptionalLong.of(ForwardFrameEvents.dataUnitId(notify)));
        }
        return super.notification(notify);
    }

    /** Numbering continues where the provider expects it. */
    @Override
    void returning(IConfirmedOperation ret)
    {
        if (ret.getType() == OperationType.CONFIRMED_PROCESS_DATA && ret.getResult() == OperationResult.NEGATIVE)
        {
            // the procedure decoded the data-unit-id of the negative return
            this.nextDataUnitId.set(this.frames.getDataUnitId());
        }
    }

    @Override
    Object detail(IConfirmedOperation ret)
    {
        if (ret.getType() == OperationType.CONFIRMED_PROCESS_DATA)
        {
            if (this.frames.getFrameDiagnostic() != null)
            {
                return this.frames.getFrameDiagnostic();
            }
            if (this.frames.getDiagnostics() != null)
            {
                return this.frames.getDiagnostics();
            }
        }
        return super.detail(ret);
    }
}
