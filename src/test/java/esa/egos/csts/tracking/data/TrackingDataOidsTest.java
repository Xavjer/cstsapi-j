package esa.egos.csts.tracking.data;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

import com.beanit.jasn1.ber.types.BerObjectIdentifier;

import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.oids.ObjectIdentifier;

/**
 * The Tracking Data identifiers of the API are those of the ASN.1 modules of
 * 922.2-B-2 (annexes C to E), as the compiler resolves them.
 */
public class TrackingDataOidsTest
{
    @Test
    public void identifiersMatchTheAsn1Modules()
    {
        same(b2.ccsds.tracking.data.object.identifiers.OidValues.buffTrkDataMsgDel, OIDs.buffTrkDataMsgDel);
        same(b2.ccsds.tracking.data.object.identifiers.OidValues.buffTrkDataMsgDelExtendedOpsParam,
             OIDs.buffTrkDataMsgDelExtendedOpsParam);
        same(b2.ccsds.tracking.data.object.identifiers.OidValues.buffTrkDataMsgDelExtendedProcParam,
             OIDs.buffTrkDataMsgDelExtendedProcParam);
        same(b2.ccsds.tracking.data.object.identifiers.OidValues.trackingDataServiceProcedures,
             OIDs.trackingDataServiceProcedures);
        same(b2.ccsds.tracking.data.buffered.tracking.data.message.delivery.pdus.OidValues.buffTrkDataDelStartPosReturnExt,
             OIDs.buffTrkDataDelStartPosReturnExt);
        same(b2.ccsds.tracking.data.service.procedure.parameters.events.directives.OidValues.pBTDMDtrackingDataTypes,
             OIDs.pBTDMDtrackingDataTypes);
    }

    private static void same(BerObjectIdentifier asn1, ObjectIdentifier api)
    {
        assertArrayEquals(api.toString(), asn1.value, api.toArray());
    }
}
