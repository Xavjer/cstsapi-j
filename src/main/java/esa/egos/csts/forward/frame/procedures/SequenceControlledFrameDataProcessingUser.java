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
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.procedures.sequencecontrolleddataprocessing.SequenceControlledDataProcessingUser;

/**
 * User side of the Sequence-Controlled Frame Data Processing procedure
 * (922.3-B-1, section 4). Every START carries the input-queue-size extension
 * (4.6.4.1.4), 'unchanged' unless the application asks for a size.
 */
public class SequenceControlledFrameDataProcessingUser extends SequenceControlledDataProcessingUser
    implements ISequenceControlledFrameDataProcessing
{
    private static final Logger LOG = Logger.getLogger(SequenceControlledFrameDataProcessingUser.class.getName());

    /** The procedure type */
    public static final ProcedureType sequenceControlledFrameDataProcessing =
        ProcedureType.of(OIDs.sequenceControlledFrameDataProcessing);

    private volatile Long inputQueueSize;

    private volatile FrameDiagnostic frameDiagnostic;

    @Override
    public ProcedureType getType()
    {
        return sequenceControlledFrameDataProcessing;
    }

    @Override
    public synchronized CstsResult requestDataProcessing(long firstDataUnitId)
    {
        return requestDataProcessing(firstDataUnitId, null);
    }

    @Override
    public synchronized CstsResult requestDataProcessing(long firstDataUnitId, Long inputQueueSize)
    {
        this.inputQueueSize = inputQueueSize;
        return super.requestDataProcessing(firstDataUnitId);
    }

    @Override
    protected Extension encodeStartInvocationExtExtension()
    {
        return ForwardFrameExtensions.scfdpStart(this.inputQueueSize);
    }

    @Override
    public FrameDiagnostic getFrameDiagnostic()
    {
        return this.frameDiagnostic;
    }

    @Override
    protected CstsResult doInformOperationReturn(IConfirmedOperation confOperation)
    {
        if (confOperation.getType() == OperationType.CONFIRMED_PROCESS_DATA
            && confOperation.getResult() == OperationResult.NEGATIVE)
        {
            SeqControlledDataProcDiagnostics diagnostics = getDiagnostics();
            try
            {
                this.frameDiagnostic = diagnostics != null && diagnostics.isExtended()
                    ? ForwardFrameExtensions.scfdpDiagnostic(diagnostics.getDiagnosticExtension())
                    : null;
            }
            catch (IOException e)
            {
                LOG.log(Level.WARNING, "Negative PROCESS-DATA return with a frame diagnostic that cannot be decoded", e);
                this.frameDiagnostic = null;
            }
        }
        return super.doInformOperationReturn(confOperation);
    }
}
