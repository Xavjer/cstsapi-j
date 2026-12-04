package esa.egos.csts.api.procedures.buffereddataprocessing;

import java.util.Collection;

import esa.egos.csts.api.operations.IProcessData;
import esa.egos.csts.api.procedures.dataprocessing.IDataProcessingInternal;

public interface IBufferedDataProcessingInternal extends IBufferedDataProcessing, IDataProcessingInternal {

	boolean isSufficientSpaceAvailable();

	/**
	 * Complete transfer mode: returns when the Input Queue can take a forward
	 * buffer of maximum size, or the procedure is no longer active.
	 * 
	 * @throws InterruptedException if interrupted while waiting
	 */
	void awaitQueueSpace() throws InterruptedException;

	/**
	 * @param processData a PROCESS-DATA invocation received while active
	 * @return whether it goes to the Input Queue; a derived procedure refuses
	 *         data units it cannot accept and reports them itself
	 */
	boolean acceptProcessData(IProcessData processData);

	void queueProcessData(Collection<IProcessData> buffer);

	void queueProcessData(IProcessData processData);

	void discardOldestUnit();

	boolean isSufficientSpaceAvailable(long size);
	
	void discardOldestUnits(int size);

}
