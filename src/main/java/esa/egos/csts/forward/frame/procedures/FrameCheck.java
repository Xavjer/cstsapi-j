package esa.egos.csts.forward.frame.procedures;

/**
 * The checks both Forward Frame data processing procedures apply to a frame
 * (922.3-B-1, 4.5.3.1 to 4.5.3.3 and 5.5.3.1 to 5.5.3.3).
 */
final class FrameCheck
{
    /** GVCID bit mask for TC frames (4.5.3.1 a) */
    static final byte[] TC_MASK = { (byte) 0xC3, (byte) 0xFF, (byte) 0xFC, 0x00 };

    /** GVCID bit mask for AOS frames (4.5.3.1 c) */
    static final byte[] AOS_MASK = { (byte) 0xFF, (byte) 0xFF, 0x00, 0x00 };

    /** GVCID bit mask for USLP frames (4.5.3.1 e) */
    static final byte[] USLP_MASK = { (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xE0 };

    private FrameCheck()
    {
    }

    /**
     * The book does not order the three checks. A frame of fewer than four
     * octets has no GVCID to compare, it is too short; otherwise the GVCID comes
     * first, then the lengths, in the order of the book.
     *
     * @return the reason to refuse the frame, null if it passes
     */
    static FrameDiagnostic check(byte[] frame, byte[] gvcidBitMask, byte[] authorizedGvcid, long minimumLength,
                                 long maximumLength)
    {
        if (frame.length < 4)
        {
            return FrameDiagnostic.FRAME_TOO_SHORT;
        }
        for (int i = 0; i < 4; i++)
        {
            // 4.5.3.1: the first four octets ANDed with the mask must equal the authorized GVCID
            if ((byte) (frame[i] & gvcidBitMask[i]) != authorizedGvcid[i])
            {
                return FrameDiagnostic.INVALID_GVCID;
            }
        }
        if (frame.length < minimumLength)
        {
            return FrameDiagnostic.FRAME_TOO_SHORT;
        }
        if (frame.length > maximumLength)
        {
            return FrameDiagnostic.FRAME_TOO_LONG;
        }
        return null;
    }

    /**
     * Checks a configured mask or GVCID: four octets (OCTET STRING (SIZE (4))).
     */
    static byte[] fourOctets(byte[] value, String what)
    {
        if (value == null || value.length != 4)
        {
            throw new IllegalArgumentException(what + " has four octets");
        }
        return value.clone();
    }
}
