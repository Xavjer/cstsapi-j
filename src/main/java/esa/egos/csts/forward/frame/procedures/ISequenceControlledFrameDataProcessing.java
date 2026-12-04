package esa.egos.csts.forward.frame.procedures;

import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.procedures.sequencecontrolleddataprocessing.ISequenceControlledDataProcessing;

/**
 * The Sequence-Controlled Frame Data Processing procedure of the Forward
 * Frame service (922.3-B-1, section 4): Sequence-Controlled Data Processing of
 * the frames of one virtual channel, which the provider checks against the
 * authorized GVCID and the permitted frame lengths.
 */
public interface ISequenceControlledFrameDataProcessing extends ISequenceControlledDataProcessing
{
    /**
     * User side: starts the procedure and sets the provider's input-queue-size
     * as part of the activation (4.6.4.1.3).
     *
     * @param firstDataUnitId the data-unit-id of the first PROCESS-DATA
     * @param inputQueueSize  the new input-queue-size, null to leave it unchanged
     * @return the result of the START attempt
     */
    CstsResult requestDataProcessing(long firstDataUnitId, Long inputQueueSize);

    /**
     * User side: why the provider refused the frame of the last negative
     * PROCESS-DATA return, null if it was refused for a reason of the parent
     * procedure (or none was refused).
     *
     * @return the frame diagnostic
     */
    FrameDiagnostic getFrameDiagnostic();
}
