package esa.egos.csts.forward.frame.procedures;

/**
 * Why a Forward Frame procedure refuses a frame (922.3-B-1, 4.5.3 and 5.5.3):
 * a negative PROCESS-DATA return of the Sequence-Controlled Frame Data
 * Processing procedure, a notification of the Buffered Frame Data Processing
 * procedure.
 */
public enum FrameDiagnostic
{
    /** The first four octets ANDed with the GVCID bit mask differ from the authorized GVCID */
    INVALID_GVCID,
    /** Shorter than the minimum frame length */
    FRAME_TOO_SHORT,
    /** Longer than the maximum frame length */
    FRAME_TOO_LONG
}
