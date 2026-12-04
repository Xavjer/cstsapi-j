package esa.egos.csts.forward.frame.procedures;

import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.operations.IStart;
import esa.egos.csts.api.procedures.buffereddataprocessing.BufferedDataProcessingUser;
import esa.egos.csts.api.procedures.impl.ProcedureType;

/**
 * User side of the Buffered Frame Data Processing procedure (922.3-B-1,
 * section 5). Every START carries the extension with the three parameters
 * (5.6.5.1.4, 5.6.5.1.6, 5.6.5.1.8), 'unchanged' unless the application asks
 * for a value. Discarded frames arrive as NOTIFY invocations; see
 * {@link ForwardFrameEvents} for their diagnostic and data-unit-id.
 */
public class BufferedFrameDataProcessingUser extends BufferedDataProcessingUser implements IBufferedFrameDataProcessing
{
    /** The procedure type */
    public static final ProcedureType bufferedFrameDataProcessing = ProcedureType.of(OIDs.bufferedFrameDataProcessing);

    @Override
    public ProcedureType getType()
    {
        return bufferedFrameDataProcessing;
    }

    @Override
    public CstsResult requestDataProcessing()
    {
        return requestDataProcessing(null, null, null);
    }

    @Override
    public synchronized CstsResult requestDataProcessing(Long inputQueueSize, Long maximumForwardBufferSize,
                                                         Long processingLatencyLimit)
    {
        IStart start = createStart();
        start.setInvocationExtension(ForwardFrameExtensions.bfdpStart(
            new ForwardFrameExtensions.BfdpStart(inputQueueSize, maximumForwardBufferSize, processingLatencyLimit))
            .getEmbeddedData());
        return forwardInvocationToProxy(start);
    }
}
