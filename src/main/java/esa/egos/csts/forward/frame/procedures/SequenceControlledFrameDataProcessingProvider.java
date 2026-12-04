package esa.egos.csts.forward.frame.procedures;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

import esa.egos.csts.api.diagnostics.SeqControlledDataProcDiagnostics;
import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.enumerations.OperationResult;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.extensions.Extension;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.operations.IConfirmedOperation;
import esa.egos.csts.api.operations.IConfirmedProcessData;
import esa.egos.csts.api.operations.IOperation;
import esa.egos.csts.api.operations.IProcessData;
import esa.egos.csts.api.parameters.impl.IntegerConfigurationParameter;
import esa.egos.csts.api.parameters.impl.OctetStringConfigurationParameter;
import esa.egos.csts.api.parameters.impl.ReadOnlyIntegerParameter;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.procedures.sequencecontrolleddataprocessing.SequenceControlledDataProcessingProvider;
import esa.egos.csts.api.states.sequencecontrolleddataprocessing.ActiveProcessing;

/**
 * Provider side of the Sequence-Controlled Frame Data Processing procedure
 * (922.3-B-1, section 4).
 * <p>
 * Service management sets the GVCID bit mask and authorized GVCID and the
 * frame lengths ({@link #setAuthorizedGvcid}, {@link #setFrameLengths}) before
 * the service instance is configured. The provider refuses a frame that does
 * not match them with a negative PROCESS-DATA return ('invalid GVCID', 'frame
 * too short', 'frame too long') and counts the frames received, submitted to
 * production and processed (read-only parameters, 4.8).
 */
public class SequenceControlledFrameDataProcessingProvider extends SequenceControlledDataProcessingProvider
    implements ISequenceControlledFrameDataProcessing
{
    private static final Logger LOG = Logger.getLogger(SequenceControlledFrameDataProcessingProvider.class.getName());

    /** The procedure type */
    public static final ProcedureType sequenceControlledFrameDataProcessing =
        ProcedureType.of(OIDs.sequenceControlledFrameDataProcessing);

    /** The input-queue-size of the START being processed, null for unchanged */
    private volatile Long requestedInputQueueSize;

    @Override
    public ProcedureType getType()
    {
        return sequenceControlledFrameDataProcessing;
    }

    @Override
    protected void initializeConfigurationParameters()
    {
        super.initializeConfigurationParameters();
        // table 4-3: readable, not dynamically modifiable
        addConfigurationParameter(new OctetStringConfigurationParameter(OIDs.pSCFDPgvcidBitMask, true, false, this));
        addConfigurationParameter(new OctetStringConfigurationParameter(OIDs.pSCFDPauthorizedGvcid, true, false, this));
        addConfigurationParameter(new IntegerConfigurationParameter(OIDs.pSCFDPminFrameLen, true, false, this));
        addConfigurationParameter(new IntegerConfigurationParameter(OIDs.pSCFDPmaxFrameLen, true, false, this));
        // table 4-4: read-only, zero at the start of the provision period (4.5.6)
        addConfigurationParameter(new ReadOnlyIntegerParameter(OIDs.pSCFDPnumberDataUnitsRcvd, this, 0));
        addConfigurationParameter(new ReadOnlyIntegerParameter(OIDs.pSCFDPnumberDataUnitsToProcessing, this, 0));
        addConfigurationParameter(new ReadOnlyIntegerParameter(OIDs.pSCFDPnumberDataUnitsProcessed, this, 0));
    }

    /**
     * Configures the virtual channel whose frames this procedure accepts.
     *
     * @param gvcidBitMask    the four octet mask for the kind of frame, see
     *                        {@link #TC_MASK}, {@link #AOS_MASK} and
     *                        {@link #USLP_MASK}
     * @param authorizedGvcid the four octets a frame ANDed with the mask must
     *                        equal
     */
    public void setAuthorizedGvcid(byte[] gvcidBitMask, byte[] authorizedGvcid)
    {
        octets(OIDs.pSCFDPgvcidBitMask).initializeValue(FrameCheck.fourOctets(gvcidBitMask, "The GVCID bit mask"));
        octets(OIDs.pSCFDPauthorizedGvcid).initializeValue(FrameCheck.fourOctets(authorizedGvcid, "The authorized GVCID"));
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
        integer(OIDs.pSCFDPminFrameLen).initializeValue(minimum);
        integer(OIDs.pSCFDPmaxFrameLen).initializeValue(maximum);
    }

    /** GVCID bit mask for TC frames (4.5.3.1 a) */
    public static final byte[] TC_MASK = FrameCheck.TC_MASK.clone();

    /** GVCID bit mask for AOS frames (4.5.3.1 c) */
    public static final byte[] AOS_MASK = FrameCheck.AOS_MASK.clone();

    /** GVCID bit mask for USLP frames (4.5.3.1 e) */
    public static final byte[] USLP_MASK = FrameCheck.USLP_MASK.clone();

    /** @return the number-of-data-units-received */
    public long getNumberDataUnitsReceived()
    {
        return counter(OIDs.pSCFDPnumberDataUnitsRcvd).getValue();
    }

    /** @return the number-of-data-units-submitted-to-processing */
    public long getNumberDataUnitsToProcessing()
    {
        return counter(OIDs.pSCFDPnumberDataUnitsToProcessing).getValue();
    }

    /** @return the number-of-data-units-processed */
    public long getNumberDataUnitsProcessed()
    {
        return counter(OIDs.pSCFDPnumberDataUnitsProcessed).getValue();
    }

    /**
     * Only the user starts the procedure.
     *
     * @return {@link CstsResult#UNEXPECTED_OPERATION_TYPE}
     */
    @Override
    public CstsResult requestDataProcessing(long firstDataUnitId, Long inputQueueSize)
    {
        return CstsResult.UNEXPECTED_OPERATION_TYPE;
    }

    /**
     * The provider refuses frames itself.
     *
     * @return null
     */
    @Override
    public FrameDiagnostic getFrameDiagnostic()
    {
        return null;
    }

    @Override
    protected void decodeStartInvocationExtExtension(Extension extension)
    {
        try
        {
            this.requestedInputQueueSize = ForwardFrameExtensions.scfdpStartInputQueueSize(extension);
        }
        catch (IOException e)
        {
            LOG.log(Level.WARNING, "START with an input-queue-size that cannot be decoded, left unchanged", e);
            this.requestedInputQueueSize = null;
        }
    }

    @Override
    public CstsResult forwardReturnToProxy(IConfirmedOperation confirmedOperation)
    {
        if (confirmedOperation.getType() != OperationType.START)
        {
            return super.forwardReturnToProxy(confirmedOperation);
        }
        Long size = this.requestedInputQueueSize;
        this.requestedInputQueueSize = null;
        CstsResult result = super.forwardReturnToProxy(confirmedOperation);
        if (size != null && confirmedOperation.getResult() == OperationResult.POSITIVE)
        {
            // 4.5.2: the input-queue-size of the START applies with the
            // activation; set after the return, so that the 'data processing
            // configuration change' notification (921.1-B-2, 4.6.4.2.3 c)
            // follows the START return the user waits for
            getInputQueueSize().setValue(size);
        }
        return result;
    }

    @Override
    protected CstsResult doInformOperationInvoke(IOperation operation)
    {
        if (operation.getType() != OperationType.CONFIRMED_PROCESS_DATA || !(getState() instanceof ActiveProcessing))
        {
            return super.doInformOperationInvoke(operation);
        }
        IConfirmedProcessData processData = (IConfirmedProcessData) operation;
        if (!verifyDataUnitId(processData))
        {
            // the book adds its checks to those of the framework (4.4.3 b); a
            // frame out of sequence is reported as such, whatever it contains
            return super.doInformOperationInvoke(operation);
        }
        byte[] frame = processData.getData() == null ? new byte[0] : processData.getData();
        FrameDiagnostic diagnostic = FrameCheck.check(frame,
                                                      octets(OIDs.pSCFDPgvcidBitMask).getValue(),
                                                      octets(OIDs.pSCFDPauthorizedGvcid).getValue(),
                                                      integer(OIDs.pSCFDPminFrameLen).getValue(),
                                                      integer(OIDs.pSCFDPmaxFrameLen).getValue());
        if (diagnostic != null)
        {
            // 4.5.3.1 to 4.5.3.3: negative return, the expected data-unit-id stays
            setDiagnostics(new SeqControlledDataProcDiagnostics(
                ForwardFrameExtensions.scfdpDiagnostic(diagnostic, "data unit " + processData.getDataUnitId()
                                                                   + ", " + frame.length + " octets")));
            processData.setDiagnostic(encodeProcessDataDiagnosticExt());
            processData.setReturnExtension(encodeProcessDataNegReturnExtension());
            return forwardReturnToProxy(processData);
        }
        return super.doInformOperationInvoke(operation);
    }

    /**
     * The framework accepts the PROCESS-DATA invocation: counted before the
     * positive return goes out (4.5.3.4 a).
     */
    @Override
    public void acceptDataUnitId(IConfirmedProcessData processData)
    {
        super.acceptDataUnitId(processData);
        counter(OIDs.pSCFDPnumberDataUnitsRcvd).increment();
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
            counter(OIDs.pSCFDPnumberDataUnitsToProcessing).increment(); // 4.5.4 a)
        }
        return processData;
    }

    @Override
    public synchronized void completeProcessing(IProcessData processData)
    {
        counter(OIDs.pSCFDPnumberDataUnitsProcessed).increment(); // 4.5.5 a)
        super.completeProcessing(processData);
    }

    private OctetStringConfigurationParameter octets(esa.egos.csts.api.oids.ObjectIdentifier oid)
    {
        return (OctetStringConfigurationParameter) getConfigurationParameter(oid);
    }

    private IntegerConfigurationParameter integer(esa.egos.csts.api.oids.ObjectIdentifier oid)
    {
        return (IntegerConfigurationParameter) getConfigurationParameter(oid);
    }

    private ReadOnlyIntegerParameter counter(esa.egos.csts.api.oids.ObjectIdentifier oid)
    {
        return (ReadOnlyIntegerParameter) getConfigurationParameter(oid);
    }
}
