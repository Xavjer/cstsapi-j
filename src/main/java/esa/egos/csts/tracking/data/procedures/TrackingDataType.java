package esa.egos.csts.tracking.data.procedures;

/**
 * The tracking data types a Tracking Data service instance delivers, the
 * values of {@code TrackingDataType} in annex E of CCSDS 922.2-B-2.
 */
public enum TrackingDataType
{
    DOPPLER_INSTANTANEOUS(0),
    DOPPLER_INTEGRATED(1),
    RANGE(2),
    CARRIER_POWER(3),
    CARRIER_POWER_TO_NOISE_SPECTRAL_DENSITY(4),
    RANGING_POWER_TO_NOISE_SPECTRAL_DENSITY(5),
    RECEIVE_FREQUENCY(6),
    TRANSMIT_FREQUENCY(7),
    TRANSMIT_FREQUENCY_RATE(8),
    /** A pair of antenna angle Tracking Data Records */
    ANTENNA_ANGLES(9);

    private final int code;

    TrackingDataType(int code)
    {
        this.code = code;
    }

    /**
     * @return the value on the wire
     */
    public int getCode()
    {
        return this.code;
    }

    /**
     * @param code a value on the wire
     * @return the tracking data type with that value
     * @throws IllegalArgumentException for a value annex E does not define
     */
    public static TrackingDataType of(long code)
    {
        for (TrackingDataType type : values())
        {
            if (type.code == code)
            {
                return type;
            }
        }
        throw new IllegalArgumentException("No tracking data type " + code);
    }
}
