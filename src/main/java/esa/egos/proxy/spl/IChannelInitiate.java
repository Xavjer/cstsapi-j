/**
 * @(#) IEE_ChannelInitiate.java
 */

package esa.egos.proxy.spl;

import java.net.ServerSocket;
import java.net.Socket;

import esa.egos.proxy.logging.IReporter;
import esa.egos.proxy.xml.ProxyConfig;

/**
 * The interface is provided to the client for transfer of encoded PDUs from a
 * single association to a single channel, residing in the Transport Mapping
 * Layer. In addition it provides methods that comprise the TCP primitives for
 * the Transport Mapping Layer as specified in reference [TCP-PROXY].
 */
public interface IChannelInitiate
{
    /**
     * Whether the association asked this channel to end its connection (PEER-ABORT, disconnect or
     * reset). The association then handles the end of the association itself, and a call of the
     * channel that is still on its way to the association has nothing left to report (C23).
     *
     * @return true once the association asked to end the connection
     */
    default boolean isClosedLocally()
    {
        return false;
    }

    /**
     * Sends an encoded PDU.
     * 
     * @param data
     * @param lg
     * @param last
     */
    void sendSLEPDU(byte[] data, boolean last);
    
    /**
     * Sends an encoded PDU, blocking.
     * 
     * @param data
     * @param lg
     * @param last
     */
    void sendSLEPDUBlocking(byte[] data, boolean last);

    /**
     * Sends a DISCONNECT request.
     */
    void sendDisconnect();

    /**
     * Sends a CONNECT request.
     * 
     * @param rspPortId
     */
    void sendConnect(String rspPortId);

    /**
     * Sends a PEER_ABORT request.
     * 
     * @param diagnostic
     */
    void sendPeerAbort(int diagnostic);

    /**
     * Sends a RESET request.
     */
    void sendReset();

    /**
     * Request the suspension of the receiving.
     */
    void suspendReceive();

    /**
     * Request a resumption of the receiving.
     */
    void resumeReceive();

    /**
     * Set the ChannelInform interface.
     * 
     * @param channelInform
     */
    void setChannelInform(IChannelInform channelInform);

    /**
     * Configure the ChannelInitiate interface.
     * 
     * @param preporter
     * @param pdatabase
     */
    void configure(IReporter preporter, ProxyConfig config);

    /**
     * Initialise the TCP Socket in the Channel.
     * 
     * @param pSock
     */
    void initialise(Socket pSock, ServerSocket sSock);

    /**
     * 
     */
    void dispose();

}
