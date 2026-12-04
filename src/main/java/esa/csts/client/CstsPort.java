package esa.csts.client;

import java.time.Duration;

/**
 * A responder port of a provider: the logical name the service instances use and where it listens.
 *
 * @param name the responder port identifier
 * @param host the host name or address of the provider
 * @param port the TCP port
 * @param heartbeat the interval of the ISP1 heartbeat, zero for none
 * @param deadFactor how many heartbeat intervals without data end the connection
 */
public record CstsPort(String name, String host, int port, Duration heartbeat, int deadFactor)
{
    public CstsPort
    {
        CstsConfig.requireText(name, "name");
        CstsConfig.requireText(host, "host");
        if (port < 1 || port > 65535)
        {
            throw new IllegalArgumentException("port " + port);
        }
        if (heartbeat.isNegative())
        {
            throw new IllegalArgumentException("heartbeat " + heartbeat);
        }
        if (deadFactor < 1)
        {
            throw new IllegalArgumentException("deadFactor " + deadFactor);
        }
    }

    /** A port with a heartbeat of 30 seconds and a dead factor of 3. */
    public static CstsPort of(String name, String host, int port)
    {
        return new CstsPort(name, host, port, Duration.ofSeconds(30), 3);
    }
}
