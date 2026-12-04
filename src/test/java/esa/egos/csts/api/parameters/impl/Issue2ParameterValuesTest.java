package esa.egos.csts.api.parameters.impl;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.oids.OIDs;

/**
 * Parameter values of framework issue 2: the parameter's own type under its
 * Published Identifier (921.1-B-2, C2.3, F3.16), C6.
 */
public class Issue2ParameterValuesTest
{
    @Test
    public void integerParametersKeepTheirType()
    {
        // BufferSize ::= IntPos: INTEGER
        EmbeddedData size = Issue2ParameterValues.ofInteger(OIDs.pBDDreturnBufferSize, 5);
        assertEquals(OIDs.pBDDreturnBufferSize, size.getOid());
        assertArrayEquals(new byte[] { 0x02, 0x01, 0x05 }, size.getData());
        // DeliveryMode: ENUMERATED
        EmbeddedData mode = Issue2ParameterValues.ofInteger(OIDs.pBDDdeliveryMode, 1);
        assertArrayEquals(new byte[] { 0x0a, 0x01, 0x01 }, mode.getData());
    }

    @Test
    public void parameterWithoutIssue2TypeHasNoValue()
    {
        assertNull(Issue2ParameterValues.ofInteger(OIDs.pACserviceUserRespTimer, 30));
        assertNull(Issue2ParameterValues.qualified(null));
    }

    @Test
    public void trackingDataTypesAreASetOfIntegers()
    {
        EmbeddedData types = Issue2ParameterValues.ofIntegerSet(OIDs.pBTDMDtrackingDataTypes, new long[] { 1, 2 });
        assertArrayEquals(new byte[] { 0x31, 0x06, 0x02, 0x01, 0x01, 0x02, 0x01, 0x02 }, types.getData());
    }
}
