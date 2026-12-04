package esa.csts.client;

import java.time.Instant;
import java.util.OptionalLong;

import esa.egos.csts.api.events.EventValue;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.operations.INotify;
import esa.egos.csts.api.procedures.impl.ProcedureInstanceIdentifier;

/**
 * A NOTIFY of the provider: an event of a procedure or of a functional resource.
 *
 * @param procedure the procedure that sent it
 * @param event the event, for example {@code OIDs.pDPdataProcessingCompleted}
 * @param time when it happened
 * @param value its value, empty for events without one
 * @param dataUnitId the data unit the event is about, for the events of the data processing
 *        procedures that name one ('processing completed' of a frame and so on)
 * @param operation the operation as the API decoded it
 */
public record Notification(ProcedureInstanceIdentifier procedure, ObjectIdentifier event, Instant time,
                           EventValue value, OptionalLong dataUnitId, INotify operation)
{
    static Notification of(INotify notify, OptionalLong dataUnitId)
    {
        EventValue value = notify.getEventValue() != null ? notify.getEventValue() : EventValue.empty();
        Instant time = notify.getEventTime() != null ? notify.getEventTime().toInstant() : Instant.EPOCH;
        return new Notification(notify.getProcedureInstanceIdentifier(), notify.getEventName().getOid(), time, value,
                                dataUnitId, notify);
    }
}
