package esa.egos.csts.forward.frame.procedures;

import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.procedures.buffereddataprocessing.IBufferedDataProcessing;

/**
 * The Buffered Frame Data Processing procedure of the Forward Frame service
 * (922.3-B-1, section 5): Buffered Data Processing of the frames of one
 * virtual channel; frames that do not match the authorized GVCID or the
 * permitted lengths are discarded and notified to the user.
 */
public interface IBufferedFrameDataProcessing extends IBufferedDataProcessing
{
    /**
     * User side: starts the procedure and sets dynamically modifiable
     * parameters of the provider as part of the activation (5.6.5.1); null
     * leaves a parameter unchanged.
     *
     * @param inputQueueSize           the input-queue-size
     * @param maximumForwardBufferSize the maximum-forward-buffer-size
     * @param processingLatencyLimit   the processing-latency-limit in
     *                                 milliseconds
     * @return the result of the START attempt
     */
    CstsResult requestDataProcessing(Long inputQueueSize, Long maximumForwardBufferSize, Long processingLatencyLimit);
}
