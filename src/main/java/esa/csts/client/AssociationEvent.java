package esa.csts.client;

import esa.egos.csts.api.diagnostics.PeerAbortDiagnostics;

/**
 * The association ended without UNBIND.
 *
 * @param kind who ended it
 * @param diagnostic the diagnostic of the PEER-ABORT, {@link PeerAbortDiagnostics#INVALID} for a protocol abort
 */
public record AssociationEvent(Kind kind, PeerAbortDiagnostics diagnostic)
{
    public enum Kind
    {
        /** The provider sent PEER-ABORT. */
        PEER_ABORT,
        /** The connection broke or the protocol failed. */
        PROTOCOL_ABORT
    }
}
