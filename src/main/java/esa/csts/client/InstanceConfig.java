package esa.csts.client;

import java.time.Duration;
import java.util.Objects;

import esa.egos.csts.api.oids.ObjectIdentifier;

/**
 * A service instance of the user side: which one it is, where its provider is, and the version.
 *
 * @param spacecraft the spacecraft identifier of the service instance identifier
 * @param facility the facility identifier of the service instance identifier
 * @param instanceNumber the instance number of the service instance identifier
 * @param peer the identifier of the provider, one of the {@link CstsConfig#peers()}
 * @param responderPort the responder port, one of the {@link CstsConfig#ports()}
 * @param version the service version, one of the {@link CstsConfig#services()} of the service type
 * @param returnTimeout how long the provider may take to return an operation before the association is aborted
 */
public record InstanceConfig(ObjectIdentifier spacecraft, ObjectIdentifier facility, int instanceNumber, String peer,
                             String responderPort, int version, Duration returnTimeout)
{
    public InstanceConfig
    {
        Objects.requireNonNull(spacecraft, "spacecraft");
        Objects.requireNonNull(facility, "facility");
        CstsConfig.requireText(peer, "peer");
        CstsConfig.requireText(responderPort, "responderPort");
        if (instanceNumber < 0)
        {
            throw new IllegalArgumentException("instanceNumber " + instanceNumber);
        }
        if (version < 1)
        {
            throw new IllegalArgumentException("version " + version);
        }
        if (returnTimeout.toSeconds() < 1)
        {
            throw new IllegalArgumentException("returnTimeout " + returnTimeout + ": at least one second");
        }
    }

    /** With a return timeout of 60 seconds. */
    public static InstanceConfig of(ObjectIdentifier spacecraft, ObjectIdentifier facility, int instanceNumber,
                                    String peer, String responderPort, int version)
    {
        return new InstanceConfig(spacecraft, facility, instanceNumber, peer, responderPort, version,
                                  Duration.ofSeconds(60));
    }
}
