package esa.egos.csts.forward.frame.procedures;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/**
 * The frame checks of 922.3-B-1, 4.5.3.1 to 4.5.3.3, for the three kinds of
 * frame.
 */
public class FrameCheckTest
{
    @Test
    public void uslpCheckIncludesSourceOrDestinationAndVirtualChannel()
    {
        // TFVN 12, SCID 0x1234, source or destination 1 (ESLT, see the note of
        // 4.5.3.1 f), VCID 7, MAP 3
        byte[] authorized = { (byte) 0xC1, 0x23, 0x48, (byte) 0xE0 };
        byte[] frame = new byte[20];
        frame[0] = (byte) 0xC1;
        frame[1] = 0x23;
        frame[2] = 0x48;
        frame[3] = (byte) 0xE3; // MAP id outside of the mask
        assertNull(FrameCheck.check(frame, FrameCheck.USLP_MASK, authorized, 10, 20));
        frame[2] = 0x40; // source instead of destination
        assertEquals(FrameDiagnostic.INVALID_GVCID, FrameCheck.check(frame, FrameCheck.USLP_MASK, authorized, 10, 20));
    }

    @Test
    public void tcCheckIgnoresFlagsAndLength()
    {
        byte[] authorized = { 0x01, 0x23, 0x14, 0x00 };
        byte[] frame = { 0x31, 0x23, 0x17, (byte) 0xFF, 0, 0, 0, 0 };
        assertNull(FrameCheck.check(frame, FrameCheck.TC_MASK, authorized, 8, 8));
    }

    @Test
    public void lengthsAndShortFrames()
    {
        byte[] authorized = { 0x48, (byte) 0xC5, 0, 0 };
        assertEquals(FrameDiagnostic.FRAME_TOO_SHORT,
                     FrameCheck.check(new byte[] { 0x48, (byte) 0xC5 }, FrameCheck.AOS_MASK, authorized, 8, 16));
        byte[] frame = new byte[17];
        frame[0] = 0x48;
        frame[1] = (byte) 0xC5;
        assertEquals(FrameDiagnostic.FRAME_TOO_LONG, FrameCheck.check(frame, FrameCheck.AOS_MASK, authorized, 8, 16));
        assertEquals(FrameDiagnostic.FRAME_TOO_SHORT,
                     FrameCheck.check(java.util.Arrays.copyOf(frame, 7), FrameCheck.AOS_MASK, authorized, 8, 16));
        // the GVCID is checked first
        frame[1] = (byte) 0xC6;
        assertEquals(FrameDiagnostic.INVALID_GVCID, FrameCheck.check(frame, FrameCheck.AOS_MASK, authorized, 8, 16));
    }
}
