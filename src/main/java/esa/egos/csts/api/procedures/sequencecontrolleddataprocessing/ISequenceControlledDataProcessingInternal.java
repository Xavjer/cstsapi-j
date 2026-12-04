package esa.egos.csts.api.procedures.sequencecontrolleddataprocessing;

import java.util.Map;

import esa.egos.csts.api.diagnostics.SeqControlledDataProcDiagnostics;
import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.operations.IConfirmedProcessData;
import esa.egos.csts.api.operations.IExecuteDirective;
import esa.egos.csts.api.procedures.dataprocessing.IDataProcessingInternal;
import esa.egos.csts.api.types.ConditionalTime;

public interface ISequenceControlledDataProcessingInternal extends ISequenceControlledDataProcessing, IDataProcessingInternal {

	void setDiagnostics(SeqControlledDataProcDiagnostics diagnostics);

	SeqControlledDataProcDiagnostics getDiagnostics();

	EmbeddedData encodeProcessDataDiagnosticExt();

	void setFirstDataUnitId(long firstDataUnitId);

	long getFirstDataUnitId();
	
	void reset() throws InterruptedException;

	boolean verifyDataUnitId(IConfirmedProcessData processData);

	/**
	 * After a START or a reset the next PROCESS-DATA must carry the
	 * first-data-unit-id.
	 */
	void restartDataUnitSequence();

	/**
	 * @return the data-unit-id the provider expects in the next PROCESS-DATA
	 *         invocation (4.8.4.2.4)
	 */
	long getExpectedDataUnitId();

	/**
	 * @return whether the latest-data-process-start-time of the PROCESS-DATA
	 *         invocation being checked has already passed
	 */
	boolean isLateData();

	/**
	 * Records a positive PROCESS-DATA return: the next data unit must have the
	 * following data-unit-id.
	 * 
	 * @param processData the accepted PROCESS-DATA invocation
	 */
	void acceptDataUnitId(IConfirmedProcessData processData);

	EmbeddedData encodeProcessDataNegReturnExtension();

	EmbeddedData encodeProcessDataPosReturnExtension();

	ConditionalTime getLatestDataProcessingTime();

	ConditionalTime getEarliestDataProcessingTime();

	boolean verifyConsistentTimeRange();

	void notifyLocked();

	Map<IConfirmedProcessData, ConditionalTime> getLatestDataProcessingTimeMap();

	Map<IConfirmedProcessData, ConditionalTime> getEarliestDataProcessingTimeMap();

	/**
	 * @param executeDirective an accepted reset directive
	 * @return the first-data-unit-id its qualifier requests
	 */
	long getRequestedFirstDataUnitId(IExecuteDirective executeDirective);
	
}
