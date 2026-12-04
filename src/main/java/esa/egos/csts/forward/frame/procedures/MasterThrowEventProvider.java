package esa.egos.csts.forward.frame.procedures;

import java.io.IOException;
import java.io.UncheckedIOException;

import com.beanit.jasn1.ber.ReverseByteArrayOutputStream;

import b2.ccsds.csts.common.types.AdditionalText;
import b2.ccsds.master.throw_.event.pdus.MasterTeExecDirNegAckDiagnosticExt;
import esa.egos.csts.api.diagnostics.ExecDirAcknowledgementDiagnostic;
import esa.egos.csts.api.diagnostics.ExecDirAcknowledgementDiagnosticType;
import esa.egos.csts.api.directives.DirectiveQualifierType;
import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.operations.IExecuteDirective;
import esa.egos.csts.api.operations.IOperation;
import esa.egos.csts.api.parameters.impl.IntegerConfigurationParameter;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.procedures.throwevent.ThrowEventProvider;
import esa.egos.csts.api.util.impl.CSTSUtils;

/**
 * Provider side of the Master Throw Event procedure of the Forward Frame
 * service (922.3-B-1, section 6).
 * <p>
 * Service management decides whether this service instance is the master one
 * ({@link #setMasterThrowEventEnabled}). The procedure refuses every directive
 * while it is disabled ('master throw event disabled') and every directive
 * that is not for a functional resource instance ('unknown directive'); the
 * application receives only the directives for functional resource instances
 * and checks that they support this service instance (6.5.3).
 */
public class MasterThrowEventProvider extends ThrowEventProvider
{
    /** The procedure type */
    public static final ProcedureType masterThrowEvent = ProcedureType.of(OIDs.masterThrowEvent);

    /** PMTEenableThrowEventType (annex F) */
    private static final long ENABLED = 0;

    private static final long DISABLED = 1;

    @Override
    public ProcedureType getType()
    {
        return masterThrowEvent;
    }

    @Override
    protected void initializeConfigurationParameters()
    {
        super.initializeConfigurationParameters();
        // table 6-2: readable, not dynamically modifiable
        addConfigurationParameter(new IntegerConfigurationParameter(OIDs.pMTEenableThrowEvent, true, false, this));
    }

    /**
     * Sets the master-throw-event-enabled parameter from the service management
     * parameter ffMasterThrowEventEnabled (6.7.2), before the service instance
     * is configured.
     *
     * @param enabled whether this service instance may throw events
     */
    public void setMasterThrowEventEnabled(boolean enabled)
    {
        enabledParameter().initializeValue(enabled ? ENABLED : DISABLED);
    }

    /** @return whether this service instance may throw events */
    public boolean isMasterThrowEventEnabled()
    {
        return enabledParameter().getValue() == ENABLED;
    }

    @Override
    protected CstsResult doInformOperationInvoke(IOperation operation)
    {
        if (operation.getType() == OperationType.EXECUTE_DIRECTIVE)
        {
            IExecuteDirective executeDirective = (IExecuteDirective) operation;
            if (!isMasterThrowEventEnabled())
            {
                // 6.5.2
                return decline(executeDirective, new ExecDirAcknowledgementDiagnostic(disabledDiagnostic()));
            }
            if (executeDirective.getDirectiveQualifier() == null
                || executeDirective.getDirectiveQualifier().getType()
                   != DirectiveQualifierType.FUNCTIONAL_RESOURCE_DIRECTIVE_QUALIFIER)
            {
                // 6.3 and 6.5.4: not for this procedure, nor another one of the service
                return decline(executeDirective,
                               new ExecDirAcknowledgementDiagnostic(ExecDirAcknowledgementDiagnosticType.UNKNOWN_DIRECTIVE));
            }
        }
        return super.doInformOperationInvoke(operation);
    }

    private CstsResult decline(IExecuteDirective executeDirective, ExecDirAcknowledgementDiagnostic diagnostic)
    {
        executeDirective.setAcknowledgement(true);
        executeDirective.setNegativeResult();
        executeDirective.setExecDirAcknowledgementDiagnostic(diagnostic);
        return forwardAcknowledgementToProxy(executeDirective);
    }

    private static EmbeddedData disabledDiagnostic()
    {
        MasterTeExecDirNegAckDiagnosticExt ext = new MasterTeExecDirNegAckDiagnosticExt();
        ext.setMasterThrowEventDisabled(new AdditionalText(CSTSUtils.encodeString("master throw event disabled")));
        try (ReverseByteArrayOutputStream os = new ReverseByteArrayOutputStream(64, true))
        {
            ext.encode(os);
            return EmbeddedData.of(OIDs.masterTeExecDirDiagExt, os.getArray());
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private IntegerConfigurationParameter enabledParameter()
    {
        return (IntegerConfigurationParameter) getConfigurationParameter(OIDs.pMTEenableThrowEvent);
    }
}
