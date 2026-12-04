package esa.egos.csts.api.types;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.procedures.impl.ProcedureType;

/**
 * A label of framework issue 2 is the Published Identifier only and matches
 * the typed labels of issue 1 with that identifier (C5).
 */
public class LabelTest
{
    private static final ProcedureType BDD = ProcedureType.of(OIDs.bufferedDataDelivery);

    @Test
    public void issue2LabelMatchesTypedLabel() throws Exception
    {
        Label typed = Label.of(OIDs.pBDDreturnBufferSize, BDD);
        Label issue2 = Label.decode(Label.of(OIDs.pBDDreturnBufferSize, BDD).encode());
        assertTrue(typed.matches(issue2));
        assertTrue(issue2.matches(typed));
        assertFalse(typed.equals(issue2));
    }

    @Test
    public void typedLabelsMatchOnlyWhenEqual()
    {
        assertTrue(Label.of(OIDs.pBDDreturnBufferSize, BDD).matches(Label.of(OIDs.pBDDreturnBufferSize, BDD)));
        assertFalse(Label.of(OIDs.pBDDreturnBufferSize, BDD)
            .matches(Label.of(OIDs.pBDDreturnBufferSize, ProcedureType.of(OIDs.buffTrkDataMsgDel))));
        assertFalse(Label.of(OIDs.pBDDreturnBufferSize, BDD).matches(Label.of(OIDs.pBDDdeliveryMode, BDD)));
        assertFalse(Label.of(OIDs.pBDDreturnBufferSize, BDD).matches(null));
    }

    @Test
    public void issue2LabelsDifferInTheirIdentifier() throws Exception
    {
        Label returnBufferSize = Label.decode(Label.of(OIDs.pBDDreturnBufferSize, BDD).encode());
        Label deliveryMode = Label.decode(Label.of(OIDs.pBDDdeliveryMode, BDD).encode());
        assertFalse(returnBufferSize.matches(deliveryMode));
    }
}
