package esa.csts.client;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.enumerations.ProcedureRole;
import esa.egos.csts.api.exceptions.ApiException;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.operations.IConfirmedOperation;
import esa.egos.csts.api.operations.ITransferData;
import esa.egos.csts.api.parameters.impl.ListOfParameters;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.procedures.informationquery.InformationQueryUser;
import esa.egos.csts.api.types.Label;
import esa.egos.csts.api.types.Time;
import esa.egos.csts.tracking.data.procedures.BufferedTrackingDataMessageDeliveryUser;
import esa.egos.csts.tracking.data.procedures.TrackingDataType;

/**
 * Tracking Data, user side (CCSDS 922.2): the segments of a Tracking Data Message (CCSDS 503.0)
 * as the provider measures them. Created by {@link CstsUser#trackingData(InstanceConfig)}, with the
 * Buffered Tracking Data Message Delivery procedure as the prime procedure and an Information
 * Query procedure (secondary, instance 0).
 * <p>
 * The START return carries the header of the message; the segments follow as {@link Segment}s.
 * The end of the data and discarded data are notifications ({@link #onNotification}).
 */
public final class TrackingDataUser extends CstsServiceUser
{
    /**
     * An atomic segment of the Tracking Data Message.
     *
     * @param generationTime when it was measured
     * @param sequenceCounter the counter of the TRANSFER-DATA
     * @param text the segment, ASCII
     */
    public record Segment(Instant generationTime, long sequenceCounter, String text)
    {
    }

    private final BufferedTrackingDataMessageDeliveryUser delivery;

    private volatile Consumer<? super Segment> segmentListener = segment -> {
    };

    TrackingDataUser(CstsUser owner, InstanceConfig config)
    {
        super(owner, OIDs.trackingDataService, config);
        try
        {
            this.delivery = procedure(BufferedTrackingDataMessageDeliveryUser.class, ProcedureRole.PRIME, 0);
            procedure(InformationQueryUser.class, ProcedureRole.SECONDARY, 0);
        }
        catch (ApiException | RuntimeException e)
        {
            throw configurationFailed(e);
        }
        configured();
    }

    /** Receives the segments, in the order the provider sent them. */
    public void onSegment(Consumer<? super Segment> listener)
    {
        this.segmentListener = Objects.requireNonNull(listener);
    }

    /**
     * START: the segments from now on (real-time delivery) or all the provider has (complete delivery);
     * which one is the provider's configuration. Completes with the header of the Tracking Data Message.
     */
    public CompletableFuture<String> start()
    {
        return invoke(OperationType.START, () -> this.delivery.requestDataDelivery(), this::header);
    }

    /** START for the segments measured between these times. Completes with the header of the message. */
    public CompletableFuture<String> start(Instant from, Instant to)
    {
        if (to.isBefore(from))
        {
            throw new IllegalArgumentException(to + " before " + from);
        }
        return invoke(OperationType.START, () -> this.delivery.requestDataDelivery(Time.of(from), Time.of(to)),
                      this::header);
    }

    public CompletableFuture<Void> stop()
    {
        return invoke(OperationType.STOP, this.delivery::endDataDelivery, ret -> null);
    }

    /** The tracking data types the provider delivers, through the Information Query procedure. */
    public CompletableFuture<Set<TrackingDataType>> trackingDataTypes()
    {
        Label label = Label.of(OIDs.pBTDMDtrackingDataTypes, ProcedureType.of(OIDs.buffTrkDataMsgDel));
        return query(ListOfParameters.of(label)).thenApply(parameters -> parameters.stream()
            .filter(p -> OIDs.pBTDMDtrackingDataTypes.equals(p.getName().getOid())).findFirst()
            .map(BufferedTrackingDataMessageDeliveryUser::trackingDataTypes)
            .orElseThrow(() -> new CstsException("GET", "no tracking data types in the return")));
    }

    /** The procedure decoded the header from the START return before the API passed it on. */
    private String header(IConfirmedOperation ret)
    {
        String header = this.delivery.getTdmHeader();
        return header != null ? header : "";
    }

    @Override
    void transferData(ITransferData data)
    {
        Instant time = data.getGenerationTime() != null ? data.getGenerationTime().toInstant() : Instant.EPOCH;
        byte[] text = data.getData() != null ? data.getData() : new byte[0];
        deliver(this.segmentListener,
                new Segment(time, data.getSequenceCounter(), new String(text, StandardCharsets.US_ASCII)));
    }
}
