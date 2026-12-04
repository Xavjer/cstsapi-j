/**
 * @(#) IEE_ChannelInform.java
 */

package esa.egos.proxy.spl;

import esa.egos.proxy.tml.ISP1ProtocolAbortDiagnostics;

/**
 * The interface is provided to the client for transfer of encoded PDUs from a
 * single channel, residing in the Transport Mapping Layer, to a single
 * association. In addition it provides methods that comprise the TCP primitives
 * for the Transport Mapping Layer as specified in reference [TCP-PROXY].
 */
public interface IChannelInform
{
    /**
     * Receives an encoded PDU.
     */
    void rcvSLEPDU(byte[] data);

    /**
     * Receives a CONNECT request.
     */
    void rcvConnect();

    /**
     * Receives a PEER_ABORT request.
     */
    void rcvPeerAbort(int diagnostic, boolean originatorIsLocal);

    /**
     * Receives an encoded PDU from the given channel. An association that ends its connection while
     * the channel delivers (C23) overrides it to tell its own channel's calls from calls it no longer
     * needs.
     *
     * @param data the PDU
     * @param from the channel that received it
     */
    default void rcvSLEPDU(byte[] data, IChannelInitiate from)
    {
        rcvSLEPDU(data);
    }

    /**
     * Receives a PEER_ABORT request from the given channel, see {@link #rcvSLEPDU(byte[], IChannelInitiate)}.
     *
     * @param diagnostic        the diagnostic
     * @param originatorIsLocal whether the local TML aborted
     * @param from              the channel that received it
     */
    default void rcvPeerAbort(int diagnostic, boolean originatorIsLocal, IChannelInitiate from)
    {
        rcvPeerAbort(diagnostic, originatorIsLocal);
    }

    /**
     * Receives a PROTOCOL_ABORT request from the given channel, see
     * {@link #rcvSLEPDU(byte[], IChannelInitiate)}.
     *
     * @param diagnostic the diagnostic
     * @param from       the channel that detected it
     */
    default void rcvProtocolAbort(ISP1ProtocolAbortDiagnostics diagnostic, IChannelInitiate from)
    {
        rcvProtocolAbort(diagnostic);
    }

    /**
     * Receives a PROTOCOL_ABORT request.
     */
    void rcvProtocolAbort(ISP1ProtocolAbortDiagnostics diagnostic);

    /**
     * Request a resumption of the sending.
     */
    void resumeXmit();

    /**
     * Request the suspension of the sending.
     */
    void suspendXmit();

}
