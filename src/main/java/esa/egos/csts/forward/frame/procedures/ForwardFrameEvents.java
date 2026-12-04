package esa.egos.csts.forward.frame.procedures;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

import com.beanit.jasn1.ber.ReverseByteArrayOutputStream;

import b2.ccsds.csts.common.types.DataUnitId;
import esa.egos.csts.api.enumerations.ParameterQualifier;
import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.operations.INotify;
import esa.egos.csts.api.parameters.impl.ParameterValue;
import esa.egos.csts.api.parameters.impl.QualifiedValues;

/**
 * The events of the Buffered Frame Data Processing procedure (922.3-B-1,
 * 5.6.7): their identifiers and their value, the data-unit-id of the
 * discarded frame embedded under pBFDPdataUnitId.
 */
public final class ForwardFrameEvents
{
    private ForwardFrameEvents()
    {
    }

    /**
     * @param diagnostic why a frame was discarded
     * @return the event identifier that notifies it
     */
    public static ObjectIdentifier eventOf(FrameDiagnostic diagnostic)
    {
        switch (diagnostic)
        {
            case INVALID_GVCID:
                return OIDs.pBFDPinvalidGvcid;
            case FRAME_TOO_SHORT:
                return OIDs.pBFDPframeTooShort;
            case FRAME_TOO_LONG:
                return OIDs.pBFDPframeTooLong;
            default:
                throw new IllegalArgumentException(String.valueOf(diagnostic));
        }
    }

    /**
     * @param notify a NOTIFY invocation
     * @return why the frame was discarded, null if the NOTIFY is not one of the
     *         BFDP frame events
     */
    public static FrameDiagnostic frameDiagnostic(INotify notify)
    {
        ObjectIdentifier event = notify.getEventName().getOid();
        if (OIDs.pBFDPinvalidGvcid.equals(event))
        {
            return FrameDiagnostic.INVALID_GVCID;
        }
        if (OIDs.pBFDPframeTooShort.equals(event))
        {
            return FrameDiagnostic.FRAME_TOO_SHORT;
        }
        if (OIDs.pBFDPframeTooLong.equals(event))
        {
            return FrameDiagnostic.FRAME_TOO_LONG;
        }
        return null;
    }

    /**
     * @param notify a NOTIFY invocation of a BFDP frame event
     * @return the data-unit-id of the discarded frame
     */
    public static long dataUnitId(INotify notify)
    {
        if (frameDiagnostic(notify) == null || notify.getEventValue().getQualifiedValues().isEmpty())
        {
            throw new IllegalArgumentException("Not a frame event: " + notify.getEventName());
        }
        QualifiedValues values = notify.getEventValue().getQualifiedValues().get(0);
        ParameterValue value = values.getParameterValues().get(0);
        EmbeddedData embedded = value.getExtended();
        if (embedded == null)
        {
            return value.getIntegerParameterValues().get(0);
        }
        DataUnitId id = new DataUnitId();
        try (ByteArrayInputStream is = new ByteArrayInputStream(embedded.getData()))
        {
            id.decode(is);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Cannot decode the data-unit-id of " + notify.getEventName(), e);
        }
        return id.longValue();
    }

    static QualifiedValues dataUnitIdValue(long dataUnitId)
    {
        QualifiedValues values = new QualifiedValues(ParameterQualifier.VALID);
        try (ReverseByteArrayOutputStream os = new ReverseByteArrayOutputStream(16, true))
        {
            new DataUnitId(dataUnitId).encode(os);
            values.getParameterValues().add(new ParameterValue(EmbeddedData.of(OIDs.pBFDPdataUnitId, os.getArray())));
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
        return values;
    }
}
