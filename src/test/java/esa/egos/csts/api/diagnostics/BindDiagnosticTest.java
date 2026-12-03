package esa.egos.csts.api.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.junit.Test;

import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.oids.OIDs;

/**
 * The BIND diagnostic goes through its extension and back (C3). Before, the
 * extension carried no data and was never decoded.
 */
public class BindDiagnosticTest
{
    @Test
    public void everyDiagnosticGoesThroughItsExtension()
    {
        for (BindDiagnostic diagnostic : BindDiagnostic.values())
        {
            if (diagnostic == BindDiagnostic.INVALID)
            {
                continue;
            }
            EmbeddedData encoded = diagnostic.encode();
            assertEquals(diagnostic.name(), OIDs.acBindDiagExt, encoded.getOid());
            assertNotNull(diagnostic.name(), encoded.getData());
            assertEquals(diagnostic, BindDiagnostic.decode(encoded));
        }
    }

    @Test
    public void undecodableExtensionIsInvalid()
    {
        assertEquals(BindDiagnostic.INVALID, BindDiagnostic.decode(EmbeddedData.of(OIDs.acBindDiagExt, new byte[] { 1, 2 })));
    }
}
