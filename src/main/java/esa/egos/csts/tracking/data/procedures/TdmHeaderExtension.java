package esa.egos.csts.tracking.data.procedures;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import com.beanit.jasn1.ber.ReverseByteArrayOutputStream;
import com.beanit.jasn1.ber.types.string.BerVisibleString;

import b2.ccsds.csts.common.types.Extended;
import b2.ccsds.tracking.data.buffered.tracking.data.message.delivery.pdus.BuffTrkDataDelStartPosReturnExt;
import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.extensions.Extension;
import esa.egos.csts.api.oids.OIDs;

/**
 * The extension of the positive START return of the Buffered Tracking Data
 * Message Delivery procedure: the TDM header (CCSDS 922.2-B-2, 4.5.2 and annex
 * D). The type is the same in both framework issues; it travels as embedded
 * data, so the framework issue of the association does not matter here.
 */
final class TdmHeaderExtension
{
    private TdmHeaderExtension()
    {
    }

    /**
     * @param tdmHeader the TDM header, VisibleString characters only
     * @return the embedded data of the positive START return
     */
    static EmbeddedData encode(String tdmHeader)
    {
        if (!isVisibleString(tdmHeader))
        {
            throw new IllegalArgumentException("A TDM header is a VisibleString: printable ASCII, space and line ends only");
        }
        BuffTrkDataDelStartPosReturnExt ext = new BuffTrkDataDelStartPosReturnExt();
        ext.setTdmHeader(new BerVisibleString(tdmHeader.getBytes(StandardCharsets.US_ASCII)));
        ext.setBuffTrkDataDelStartPosReturnExtExtension(Extension.notUsed().encode(new Extended()));
        try (ReverseByteArrayOutputStream os = new ReverseByteArrayOutputStream(tdmHeader.length() + 32, true))
        {
            ext.encode(os);
            return EmbeddedData.of(OIDs.buffTrkDataDelStartPosReturnExt, os.getArray());
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Cannot encode the TDM header", e);
        }
    }

    /**
     * @param extension the extension of a positive START return
     * @return the TDM header it carries
     * @throws IOException if it carries no TDM header or cannot be decoded
     */
    static String decode(Extension extension) throws IOException
    {
        if (extension == null || !extension.isUsed()
            || !OIDs.buffTrkDataDelStartPosReturnExt.equals(extension.getEmbeddedData().getOid()))
        {
            throw new IOException("The positive START return carries no TDM header: " + extension);
        }
        BuffTrkDataDelStartPosReturnExt ext = new BuffTrkDataDelStartPosReturnExt();
        try (ByteArrayInputStream is = new ByteArrayInputStream(extension.getEmbeddedData().getData()))
        {
            ext.decode(is);
        }
        return new String(ext.getTdmHeader().value, StandardCharsets.US_ASCII);
    }

    /**
     * VisibleString holds the printable ASCII characters and space; the header
     * is text in KVN, so line ends are allowed as well (a TDM header has
     * several lines).
     */
    private static boolean isVisibleString(String text)
    {
        for (int i = 0; i < text.length(); i++)
        {
            char c = text.charAt(i);
            if ((c < 0x20 || c > 0x7e) && c != '\n' && c != '\r')
            {
                return false;
            }
        }
        return true;
    }
}
