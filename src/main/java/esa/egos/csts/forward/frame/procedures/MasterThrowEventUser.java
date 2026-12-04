package esa.egos.csts.forward.frame.procedures;

import esa.egos.csts.api.diagnostics.ExecDirAcknowledgementDiagnostic;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.operations.IExecuteDirective;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.procedures.throwevent.ThrowEventUser;

/**
 * User side of the Master Throw Event procedure of the Forward Frame service
 * (922.3-B-1, section 6).
 */
public class MasterThrowEventUser extends ThrowEventUser
{
    /** The procedure type */
    public static final ProcedureType masterThrowEvent = ProcedureType.of(OIDs.masterThrowEvent);

    @Override
    public ProcedureType getType()
    {
        return masterThrowEvent;
    }

    /**
     * @param acknowledgement an EXECUTE-DIRECTIVE acknowledgement
     * @return whether the provider refused the directive because this service
     *         instance may not throw events (6.6.2.1 b)
     */
    public static boolean isMasterThrowEventDisabled(IExecuteDirective acknowledgement)
    {
        ExecDirAcknowledgementDiagnostic diagnostic = acknowledgement.getExecDirAcknowledgementDiagnostic();
        return diagnostic != null && diagnostic.isExtended() && diagnostic.getDiagnosticExtension() != null
               && OIDs.masterTeExecDirDiagExt.equals(diagnostic.getDiagnosticExtension().getOid());
    }
}
