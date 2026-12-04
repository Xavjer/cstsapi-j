package esa.csts.client;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.oids.ObjectIdentifier;

/**
 * The configuration of the user side, in code instead of a UserConfig file: who this application
 * is, the providers it may bind to, where they listen, and the service versions it speaks.
 *
 * <pre>{@code
 * CstsConfig config = CstsConfig.builder("MCS")
 *     .peer(CstsPeer.unauthenticated("STATION"))
 *     .port(CstsPort.of("STATION_MD", "10.0.0.5", 5100))
 *     .build();
 * }</pre>
 *
 * @param localId the identifier of this application, as the providers know it
 * @param localPassword the password of this application in hexadecimal, empty without authentication
 * @param peers the providers this application binds to
 * @param ports the responder ports of the providers
 * @param services the service types and versions this application speaks
 * @param authenticationDelay the accepted age of credentials
 */
public record CstsConfig(String localId, String localPassword, List<CstsPeer> peers, List<CstsPort> ports,
                         List<ServiceVersion> services, Duration authenticationDelay)
{
    /** Monitored Data versions 1 (framework B-1) and 2 (B-2), CCSDS 922.1. */
    public static final List<ServiceVersion> MONITORED_DATA =
        List.of(new ServiceVersion(OIDs.monitoredData, 1, 1), new ServiceVersion(OIDs.monitoredData, 2, 2));

    /** Tracking Data versions 1 (framework B-1) and 2 (B-2), CCSDS 922.2. */
    public static final List<ServiceVersion> TRACKING_DATA =
        List.of(new ServiceVersion(OIDs.trackingDataService, 1, 1), new ServiceVersion(OIDs.trackingDataService, 2, 2));

    /** Forward Frame version 1 (framework B-2), CCSDS 922.3. */
    public static final List<ServiceVersion> FORWARD_FRAME = List.of(new ServiceVersion(OIDs.forwardFrame, 2, 1));

    /**
     * A version of a service type and the issue of the framework it uses.
     *
     * @param type the service type, for example {@link OIDs#monitoredData}
     * @param framework the issue of the framework, 1 (921.1-B-1) or 2 (B-2)
     * @param version the service version
     */
    public record ServiceVersion(ObjectIdentifier type, int framework, int version)
    {
        public ServiceVersion
        {
            Objects.requireNonNull(type, "type");
            if (framework != 1 && framework != 2)
            {
                throw new IllegalArgumentException("framework issue " + framework + ": 1 or 2");
            }
            if (version < 1)
            {
                throw new IllegalArgumentException("service version " + version);
            }
        }
    }

    public CstsConfig
    {
        requireText(localId, "localId");
        Objects.requireNonNull(localPassword, "localPassword");
        if (!localPassword.matches("([0-9a-fA-F]{2})*"))
        {
            throw new IllegalArgumentException("localPassword: hexadecimal octets");
        }
        peers = List.copyOf(peers);
        ports = List.copyOf(ports);
        services = List.copyOf(services);
        if (peers.isEmpty() || ports.isEmpty() || services.isEmpty())
        {
            throw new IllegalArgumentException("at least one peer, port and service version");
        }
        if (authenticationDelay.isNegative() || authenticationDelay.isZero())
        {
            throw new IllegalArgumentException("authenticationDelay " + authenticationDelay);
        }
    }

    public static Builder builder(String localId)
    {
        return new Builder(localId);
    }

    /** The configuration in the format of the UserConfig files (schema UserConfig1.xsd). */
    String toXml()
    {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<UserConfig proxy_role=\"INITIATOR\"").append(attribute("local_id", this.localId))
            .append(attribute("local_password", this.localPassword)).append(" startup_timer=\"180\"")
            .append(" non_useheartbeat=\"true\"")
            .append(attribute("authentication_delay", Long.toString(Math.max(1, this.authenticationDelay.toSeconds()))))
            .append(" transfer_type=\"COMPLETE\" transmit_queue_size=\"10\">\n");
        xml.append("  <service_types>\n");
        for (ObjectIdentifier type : this.services.stream().map(ServiceVersion::type).distinct().toList())
        {
            xml.append("    <service_type").append(attribute("srv_id", Arrays.toString(type.toArray())))
                .append(">\n      <srv_versions>\n");
            for (ServiceVersion version : this.services)
            {
                if (version.type().equals(type))
                {
                    xml.append("        <srv_version sfw=\"").append(version.framework()).append("\">")
                        .append(version.version()).append("</srv_version>\n");
                }
            }
            xml.append("      </srv_versions>\n    </service_type>\n");
        }
        xml.append("  </service_types>\n  <remote_peers>\n");
        for (CstsPeer peer : this.peers)
        {
            xml.append("    <remote_peer").append(attribute("id", peer.id()))
                .append(attribute("authentication_mode", peer.authentication().configValue()))
                .append(attribute("password", peer.password())).append("/>\n");
        }
        xml.append("  </remote_peers>\n  <foreign_logical_ports>\n");
        for (CstsPort port : this.ports)
        {
            xml.append("    <logical_port").append(attribute("port_name", port.name()))
                .append(attribute("port_heartbeat_timer", Long.toString(port.heartbeat().toSeconds())))
                .append(attribute("port_dead_factor", Integer.toString(port.deadFactor())))
                .append(" tcp_xmit_buffer_size=\"65536\" tcp_recv_buffer_size=\"65536\">\n")
                .append("      <port_data").append(attribute("hostname", port.host()))
                .append(attribute("port_number", Integer.toString(port.port()))).append("/>\n")
                .append("    </logical_port>\n");
        }
        xml.append("  </foreign_logical_ports>\n  <portlist default=\"ISP1\"/>\n</UserConfig>\n");
        return xml.toString();
    }

    private static String attribute(String name, String value)
    {
        StringBuilder escaped = new StringBuilder(value.length());
        for (char c : value.toCharArray())
        {
            switch (c)
            {
            case '&' -> escaped.append("&amp;");
            case '<' -> escaped.append("&lt;");
            case '>' -> escaped.append("&gt;");
            case '"' -> escaped.append("&quot;");
            default -> escaped.append(c);
            }
        }
        return " " + name + "=\"" + escaped + "\"";
    }

    static String requireText(String value, String name)
    {
        if (value == null || value.isBlank())
        {
            throw new IllegalArgumentException(name + " is empty");
        }
        return value;
    }

    /** Builds a {@link CstsConfig}; the three services of this API by default. */
    public static final class Builder
    {
        private final String localId;

        private String localPassword = "";

        private final List<CstsPeer> peers = new ArrayList<>();

        private final List<CstsPort> ports = new ArrayList<>();

        private List<ServiceVersion> services = new ArrayList<>();

        private Duration authenticationDelay = Duration.ofSeconds(180);

        private Builder(String localId)
        {
            this.localId = localId;
            this.services.addAll(MONITORED_DATA);
            this.services.addAll(TRACKING_DATA);
            this.services.addAll(FORWARD_FRAME);
        }

        public Builder localPassword(String hex)
        {
            this.localPassword = hex;
            return this;
        }

        public Builder peer(CstsPeer peer)
        {
            this.peers.add(peer);
            return this;
        }

        public Builder port(CstsPort port)
        {
            this.ports.add(port);
            return this;
        }

        /** Replaces the service versions, for example with {@link CstsConfig#MONITORED_DATA} alone. */
        public Builder services(List<ServiceVersion> versions)
        {
            this.services = new ArrayList<>(versions);
            return this;
        }

        public Builder authenticationDelay(Duration delay)
        {
            this.authenticationDelay = delay;
            return this;
        }

        public CstsConfig build()
        {
            return new CstsConfig(this.localId, this.localPassword, this.peers, this.ports, this.services,
                                  this.authenticationDelay);
        }
    }
}
