package esa.egos.csts.forward.frame.procedures;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.enumerations.EventValueType;
import esa.egos.csts.api.enumerations.OperationResult;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.events.Event;
import esa.egos.csts.api.events.EventValue;
import esa.egos.csts.api.events.IEvent;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.operations.IConfirmedOperation;
import esa.egos.csts.api.operations.INotify;
import esa.egos.csts.api.operations.IOperation;
import esa.egos.csts.api.operations.IProcessData;
import esa.egos.csts.api.operations.IStart;
import esa.egos.csts.api.parameters.impl.IntegerConfigurationParameter;
import esa.egos.csts.api.parameters.impl.OctetStringConfigurationParameter;
import esa.egos.csts.api.parameters.impl.ReadOnlyIntegerParameter;
import esa.egos.csts.api.procedures.buffereddataprocessing.BufferedDataProcessingProvider;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.types.Time;

/**
 * Provider side of the Buffered Frame Data Processing procedure (922.3-B-1,
 * section 5).
 * <p>
 * Service management sets the transfer mode, the GVCID bit mask and
 * authorized GVCID and the frame lengths before the service instance is
 * configured. A frame that does not match them is discarded and notified with
 * the event 'invalid GVCID', 'frame too short' or 'frame too long', whose
 * value is the data-unit-id of the frame (5.5.3, 5.6.7). The procedure counts
 * the frames received, submitted to production and processed (5.8).
 */
public class BufferedFrameDataProcessingProvider extends BufferedDataProcessingProvider
    implements IBufferedFrameDataProcessing
{
    private static final Logger LOG = Logger.getLogger(BufferedFrameDataProcessingProvider.class.getName());

    /** The procedure type */
    public static final ProcedureType bufferedFrameDataProcessing = ProcedureType.of(OIDs.bufferedFrameDataProcessing);

    /** GVCID bit mask for TC frames */
    public static final byte[] TC_MASK = FrameCheck.TC_MASK.clone();

    /** GVCID bit mask for AOS frames */
    public static final byte[] AOS_MASK = FrameCheck.AOS_MASK.clone();

    /** GVCID bit mask for USLP frames */
    public static final byte[] USLP_MASK = FrameCheck.USLP_MASK.clone();

    /** The values of the START being processed */
    private volatile ForwardFrameExtensions.BfdpStart requestedStart;

    @Override
    public ProcedureType getType()
    {
        return bufferedFrameDataProcessing;
    }

    @Override
    protected void initializeConfigurationParameters()
    {
        super.initializeConfigurationParameters();
        // table 5-3: readable, not dynamically modifiable
        addConfigurationParameter(new OctetStringConfigurationParameter(OIDs.pBFDPgvcidBitMask, true, false, this));
        addConfigurationParameter(new OctetStringConfigurationParameter(OIDs.pBFDPauthorizedGvcid, true, false, this));
        addConfigurationParameter(new IntegerConfigurationParameter(OIDs.pBFDPminFrameLen, true, false, this));
        addConfigurationParameter(new IntegerConfigurationParameter(OIDs.pBFDPmaxFrameLen, true, false, this));
        // table 5-4: read-only, zero at the start of the provision period (5.5.6)
        addConfigurationParameter(new ReadOnlyIntegerParameter(OIDs.pBFDPnumberDataUnitsRcvd, this, 0));
        addConfigurationParameter(new ReadOnlyIntegerParameter(OIDs.pBFDPnumberDataUnitsToProcessing, this, 0));
        addConfigurationParameter(new ReadOnlyIntegerParameter(OIDs.pBFDPnumberDataUnitsProcessed, this, 0));
    }

    @Override
    protected void initializeEvents()
    {
        super.initializeEvents();
        getEvents().add(new Event(OIDs.pBFDPinvalidGvcid, getProcedureInstanceIdentifier()));
        getEvents().add(new Event(OIDs.pBFDPframeTooShort, getProcedureInstanceIdentifier()));
        getEvents().add(new Event(OIDs.pBFDPframeTooLong, getProcedureInstanceIdentifier()));
    }

    /**
     * Configures the virtual channel whose frames this procedure accepts.
     *
     * @param gvcidBitMask    the four octet mask for the kind of frame
     * @param authorizedGvcid the four octets a frame ANDed with the mask must
     *                        equal
     */
    public void setAuthorizedGvcid(byte[] gvcidBitMask, byte[] authorizedGvcid)
    {
        octets(OIDs.pBFDPgvcidBitMask).initializeValue(FrameCheck.fourOctets(gvcidBitMask, "The GVCID bit mask"));
        octets(OIDs.pBFDPauthorizedGvcid).initializeValue(FrameCheck.fourOctets(authorizedGvcid, "The authorized GVCID"));
    }

    /**
     * Configures the permitted frame lengths, equal for fixed-length frames.
     *
     * @param minimum the minimum frame length in octets
     * @param maximum the maximum frame length in octets
     */
    public void setFrameLengths(long minimum, long maximum)
    {
        if (minimum < 1 || maximum < minimum)
        {
            throw new IllegalArgumentException("Frame lengths " + minimum + " to " + maximum);
        }
        integer(OIDs.pBFDPminFrameLen).initializeValue(minimum);
        integer(OIDs.pBFDPmaxFrameLen).initializeValue(maximum);
    }

    /** @return the number-of-data-units-received */
    public long getNumberDataUnitsReceived()
    {
        return counter(OIDs.pBFDPnumberDataUnitsRcvd).getValue();
    }

    /** @return the number-of-data-units-submitted-to-processing */
    public long getNumberDataUnitsToProcessing()
    {
        return counter(OIDs.pBFDPnumberDataUnitsToProcessing).getValue();
    }

    /** @return the number-of-data-units-processed */
    public long getNumberDataUnitsProcessed()
    {
        return counter(OIDs.pBFDPnumberDataUnitsProcessed).getValue();
    }

    /**
     * Only the user starts the procedure.
     *
     * @return {@link CstsResult#UNEXPECTED_OPERATION_TYPE}
     */
    @Override
    public CstsResult requestDataProcessing(Long inputQueueSize, Long maximumForwardBufferSize, Long processingLatencyLimit)
    {
        return CstsResult.UNEXPECTED_OPERATION_TYPE;
    }

    @Override
    protected CstsResult doInformOperationInvoke(IOperation operation)
    {
        if (operation.getType() == OperationType.START)
        {
            try
            {
                this.requestedStart = ForwardFrameExtensions.bfdpStart(((IStart) operation).getInvocationExtension());
            }
            catch (IOException e)
            {
                LOG.log(Level.WARNING, "START with parameter values that cannot be decoded, left unchanged", e);
                this.requestedStart = null;
            }
        }
        return super.doInformOperationInvoke(operation);
    }

    @Override
    public CstsResult forwardReturnToProxy(IConfirmedOperation confirmedOperation)
    {
        if (confirmedOperation.getType() != OperationType.START)
        {
            return super.forwardReturnToProxy(confirmedOperation);
        }
        ForwardFrameExtensions.BfdpStart start = this.requestedStart;
        this.requestedStart = null;
        boolean changed = false;
        if (start != null && confirmedOperation.getResult() == OperationResult.POSITIVE)
        {
            // 5.5.2: the values of the START apply with the activation, one
            // 'data processing configuration change' reports them together
            changed = apply(getInputQueueSize(), start.inputQueueSize)
                      | apply(getMaximumForwardBufferSize(), start.maximumForwardBufferSize)
                      | apply(getProcessingLatencyLimit(), start.processingLatencyLimit);
        }
        CstsResult result = super.forwardReturnToProxy(confirmedOperation);
        if (changed)
        {
            processConfigurationChange(getInputQueueSize());
        }
        return result;
    }

    private static boolean apply(IntegerConfigurationParameter parameter, Long value)
    {
        if (value == null || value == parameter.getValue())
        {
            return false;
        }
        parameter.update(value);
        return true;
    }

    /**
     * 5.5.3.1 to 5.5.3.4: a frame that passes the checks is counted and goes to
     * the Input Queue, one that does not is notified and discarded.
     */
    @Override
    public boolean acceptProcessData(IProcessData processData)
    {
        byte[] frame = processData.getData() == null ? new byte[0] : processData.getData();
        FrameDiagnostic diagnostic = FrameCheck.check(frame,
                                                      octets(OIDs.pBFDPgvcidBitMask).getValue(),
                                                      octets(OIDs.pBFDPauthorizedGvcid).getValue(),
                                                      integer(OIDs.pBFDPminFrameLen).getValue(),
                                                      integer(OIDs.pBFDPmaxFrameLen).getValue());
        if (diagnostic == null)
        {
            counter(OIDs.pBFDPnumberDataUnitsRcvd).increment();
            return true;
        }
        IEvent event = getEvent(ForwardFrameEvents.eventOf(diagnostic));
        EventValue value = new EventValue(EventValueType.QUALIFIED_VALUES);
        value.getQualifiedValues().add(ForwardFrameEvents.dataUnitIdValue(processData.getDataUnitId()));
        event.fire(value, Time.now());
        INotify notify = createNotify();
        notify.setEventName(event.getName());
        notify.setEventValue(event.getValue());
        notify.setEventTime(event.getTime());
        notify.setInvocationExtension(encodeNotifyInvocationExtension(false));
        getState().process(notify);
        return false;
    }

    @Override
    public IProcessData fetchAndProcess()
    {
        return submitted(super.fetchAndProcess());
    }

    @Override
    public IProcessData fetchAndProcessBlocking() throws InterruptedException
    {
        return submitted(super.fetchAndProcessBlocking());
    }

    private IProcessData submitted(IProcessData processData)
    {
        if (processData != null)
        {
            counter(OIDs.pBFDPnumberDataUnitsToProcessing).increment(); // 5.5.4 a)
        }
        return processData;
    }

    @Override
    public synchronized void completeProcessing(IProcessData processData)
    {
        counter(OIDs.pBFDPnumberDataUnitsProcessed).increment(); // 5.5.5 a)
        super.completeProcessing(processData);
    }

    private OctetStringConfigurationParameter octets(ObjectIdentifier oid)
    {
        return (OctetStringConfigurationParameter) getConfigurationParameter(oid);
    }

    private IntegerConfigurationParameter integer(ObjectIdentifier oid)
    {
        return (IntegerConfigurationParameter) getConfigurationParameter(oid);
    }

    private ReadOnlyIntegerParameter counter(ObjectIdentifier oid)
    {
        return (ReadOnlyIntegerParameter) getConfigurationParameter(oid);
    }
}
