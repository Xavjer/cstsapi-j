package esa.egos.csts.tracking.data.procedures;

import java.util.Set;

import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.procedures.buffereddatadelivery.IBufferedDataDelivery;
import esa.egos.csts.api.types.Time;

/**
 * The Buffered Tracking Data Message Delivery procedure, prime procedure of
 * the Tracking Data service (CCSDS 922.2-B-2, section 4). Derived from the
 * Buffered Data Delivery procedure: the positive START return carries the TDM
 * header, each TRANSFER-DATA one TDM atomic segment (annex B).
 */
public interface IBufferedTrackingDataMessageDelivery extends IBufferedDataDelivery
{
    /**
     * User side: the TDM header of the last positive START return, null before.
     * Provider side: the header sent with the last positive START return.
     *
     * @return the TDM header
     */
    String getTdmHeader();

    /**
     * @return the tracking data types this procedure delivers (the
     *         configuration parameter tracking-data-types)
     */
    Set<TrackingDataType> getTrackingDataTypes();

    /**
     * Provider side: transfers one TDM atomic segment (a metadata section and a
     * data section with one measurement, or a pair of antenna angles).
     *
     * @param atomicSegment  the segment in KVN, ASCII
     * @param generationTime the time tag of its measurement
     * @return the result of the transfer attempt
     */
    CstsResult transferAtomicSegment(String atomicSegment, Time generationTime);
}
