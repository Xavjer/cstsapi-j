package esa.egos.csts.api.states.sequencecontrolleddataprocessing;

import java.util.logging.Level;
import java.util.logging.Logger;

import esa.egos.csts.api.diagnostics.ExecDirAcknowledgementDiagnostic;
import esa.egos.csts.api.diagnostics.ExecDirAcknowledgementDiagnosticType;
import esa.egos.csts.api.operations.IExecuteDirective;
import esa.egos.csts.api.procedures.sequencecontrolleddataprocessing.ISequenceControlledDataProcessingInternal;

/**
 * Reads the next-data-unit-id of a 'reset' directive before it is
 * acknowledged, so that a directive without a usable qualifier is refused
 * instead of failing after the positive acknowledgement.
 */
final class ResetQualifier {

	private static final Logger LOG = Logger.getLogger(ResetQualifier.class.getName());

	private ResetQualifier() {
	}

	/**
	 * @return the requested next-data-unit-id, or null after setting a negative
	 *         acknowledgement with 'unknown qualifier' on the directive
	 */
	static Long of(ISequenceControlledDataProcessingInternal procedure, IExecuteDirective executeDirective) {
		try {
			return procedure.getRequestedFirstDataUnitId(executeDirective);
		} catch (RuntimeException e) {
			LOG.log(Level.WARNING, "Reset directive without a next-data-unit-id: " + e);
			executeDirective.setNegativeResult();
			executeDirective.setExecDirAcknowledgementDiagnostic(
					new ExecDirAcknowledgementDiagnostic(ExecDirAcknowledgementDiagnosticType.UNKNOWN_QUALIFIER));
			return null;
		}
	}
}
