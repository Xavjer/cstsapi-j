package esa.csts.client;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.enumerations.ProcedureRole;
import esa.egos.csts.api.exceptions.ApiException;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.operations.IConfirmedOperation;
import esa.egos.csts.api.operations.IStart;
import esa.egos.csts.api.operations.ITransferData;
import esa.egos.csts.api.parameters.impl.ListOfParameters;
import esa.egos.csts.api.parameters.impl.QualifiedParameter;
import esa.egos.csts.api.procedures.IProcedure;
import esa.egos.csts.api.procedures.cyclicreport.CyclicReportUser;
import esa.egos.csts.api.procedures.impl.ProcedureInstanceIdentifier;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.procedures.informationquery.InformationQueryUser;
import esa.egos.csts.api.procedures.notification.NotificationUser;
import esa.egos.csts.monitored.data.procedures.IOnChangeCyclicReport;
import esa.egos.csts.monitored.data.procedures.OnChangeCyclicReportUser;

/**
 * Monitored Data, user side (CCSDS 922.1): cyclic reports of parameter values, queries and
 * notifications of events. Created by {@link CstsUser#monitoredData(InstanceConfig)}.
 *
 * <pre>{@code
 * try (MonitoredDataUser md = csts.monitoredData(instance)) {
 *     md.onCyclicReport(report -> show(report.parameters()));
 *     md.bind().join();
 *     md.startCyclicReport(Duration.ofSeconds(1), ListOfParameters.of(antennaAzimuth)).join();
 *     ...
 * }
 * }</pre>
 */
public final class MonitoredDataUser extends CstsServiceUser
{
    /**
     * The procedures of a service instance unless given: the on-change-option cyclic report as the
     * prime procedure, an Information Query and a Notification procedure, secondary instance 0 each.
     * Providers differ; the procedures of the user side must have the identifiers the provider uses.
     */
    public static final List<ProcedureInstanceIdentifier> DEFAULT_PROCEDURES =
        List.of(ProcedureInstanceIdentifier.of(ProcedureType.of(OIDs.ocoCyclicReport), ProcedureRole.PRIME, 0),
                ProcedureInstanceIdentifier.of(ProcedureType.of(OIDs.informationQuery), ProcedureRole.SECONDARY, 0),
                ProcedureInstanceIdentifier.of(ProcedureType.of(OIDs.notification), ProcedureRole.SECONDARY, 0));

    /**
     * Parameter values of a cyclic report.
     *
     * @param procedure the cyclic report procedure
     * @param generationTime when the provider sampled them
     * @param sequenceCounter the counter of the TRANSFER-DATA, consecutive within an activation
     * @param parameters the values
     */
    public record CyclicReport(ProcedureInstanceIdentifier procedure, Instant generationTime, long sequenceCounter,
                               List<QualifiedParameter> parameters)
    {
        public CyclicReport
        {
            parameters = List.copyOf(parameters);
        }
    }

    private volatile Consumer<? super CyclicReport> cyclicReportListener = report -> {
    };

    MonitoredDataUser(CstsUser owner, InstanceConfig config, List<ProcedureInstanceIdentifier> procedures)
    {
        super(owner, OIDs.monitoredData, config);
        try
        {
            for (ProcedureInstanceIdentifier identifier : procedures)
            {
                ObjectIdentifier type = identifier.getType().getOid();
                if (type.equals(OIDs.ocoCyclicReport))
                {
                    procedure(OnChangeCyclicReportUser.class, identifier);
                }
                else if (type.equals(OIDs.cyclicReport))
                {
                    procedure(CyclicReportUser.class, identifier);
                }
                else if (type.equals(OIDs.informationQuery))
                {
                    procedure(InformationQueryUser.class, identifier);
                }
                else if (type.equals(OIDs.notification))
                {
                    procedure(NotificationUser.class, identifier);
                }
                else
                {
                    throw new IllegalArgumentException("not a procedure of Monitored Data: " + identifier);
                }
            }
        }
        catch (ApiException | RuntimeException e)
        {
            throw configurationFailed(e);
        }
        configured();
    }

    /** Receives the cyclic reports of all cyclic report procedures. */
    public void onCyclicReport(Consumer<? super CyclicReport> listener)
    {
        this.cyclicReportListener = Objects.requireNonNull(listener);
    }

    /** START of the first cyclic report procedure: these parameters every {@code cycle}. */
    public CompletableFuture<Void> startCyclicReport(Duration cycle, ListOfParameters parameters)
    {
        return startCyclicReport(null, cycle, parameters, false);
    }

    /**
     * START of a cyclic report procedure.
     *
     * @param procedure the procedure, {@code null} for the first (the prime one, else the secondary one with the
     *        lowest instance number)
     * @param cycle the delivery cycle, in milliseconds on the wire
     * @param parameters the parameters to report
     * @param onChange only the values that changed since the last report; needs the on-change-option procedure
     */
    public CompletableFuture<Void> startCyclicReport(ProcedureInstanceIdentifier procedure, Duration cycle,
                                                     ListOfParameters parameters, boolean onChange)
    {
        Objects.requireNonNull(parameters, "parameters");
        if (cycle.isNegative() || cycle.isZero())
        {
            throw new IllegalArgumentException("cycle " + cycle);
        }
        CyclicReportUser report = find(CyclicReportUser.class, procedure);
        if (onChange && !(report instanceof IOnChangeCyclicReport))
        {
            throw new IllegalArgumentException(report.getProcedureInstanceIdentifier() + " has no on-change option");
        }
        long millis = cycle.toMillis();
        return invoke(OperationType.START,
                      () -> report instanceof IOnChangeCyclicReport changes
                          ? changes.requestCyclicReport(millis, onChange, parameters)
                          : report.requestCyclicReport(millis, parameters),
                      ret -> null);
    }

    public CompletableFuture<Void> stopCyclicReport()
    {
        return stopCyclicReport(null);
    }

    public CompletableFuture<Void> stopCyclicReport(ProcedureInstanceIdentifier procedure)
    {
        CyclicReportUser report = find(CyclicReportUser.class, procedure);
        return invoke(OperationType.STOP, report::endCyclicReport, ret -> null);
    }

    /** START of the first notification procedure for these events; they arrive at {@link #onNotification}. */
    public CompletableFuture<Void> startNotification(ListOfParameters events)
    {
        return startNotification(null, events);
    }

    public CompletableFuture<Void> startNotification(ProcedureInstanceIdentifier procedure, ListOfParameters events)
    {
        Objects.requireNonNull(events, "events");
        NotificationUser notification = find(NotificationUser.class, procedure);
        return invoke(OperationType.START, () -> notification.requestNotification(events), ret -> null);
    }

    public CompletableFuture<Void> stopNotification()
    {
        return stopNotification(null);
    }

    public CompletableFuture<Void> stopNotification(ProcedureInstanceIdentifier procedure)
    {
        NotificationUser notification = find(NotificationUser.class, procedure);
        return invoke(OperationType.STOP, notification::endNotification, ret -> null);
    }

    @Override
    void transferData(ITransferData data)
    {
        IProcedure procedure = unwrap().getProcedure(data.getProcedureInstanceIdentifier());
        if (procedure instanceof CyclicReportUser report)
        {
            // the procedure decoded the values of this TRANSFER-DATA before the API passed it on
            deliver(this.cyclicReportListener,
                    new CyclicReport(data.getProcedureInstanceIdentifier(), data.getGenerationTime().toInstant(),
                                     data.getSequenceCounter(), report.getQualifiedParameters()));
        }
        else
        {
            super.transferData(data);
        }
    }

    /** The diagnostic of a START the procedure decoded from its extension: the list of parameters it refused. */
    @Override
    Object detail(IConfirmedOperation ret)
    {
        if (ret instanceof IStart start && start.getStartDiagnostic() != null && start.getStartDiagnostic().isExtended())
        {
            IProcedure procedure = unwrap().getProcedure(ret.getProcedureInstanceIdentifier());
            if (procedure instanceof CyclicReportUser report && report.getStartDiagnostic() != null)
            {
                return report.getStartDiagnostic();
            }
            if (procedure instanceof NotificationUser notification
                && notification.getListOfParametersDiagnostics() != null)
            {
                return notification.getListOfParametersDiagnostics();
            }
        }
        return super.detail(ret);
    }
}
