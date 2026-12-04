package esa.egos.csts.api.states.buffereddataprocessing;

import java.util.Collection;
import java.util.List;
import java.util.Collections;
import java.util.ArrayList;
import esa.egos.csts.api.diagnostics.PeerAbortDiagnostics;
import esa.egos.csts.api.enumerations.DataTransferMode;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.operations.IForwardBuffer;
import esa.egos.csts.api.operations.INotify;
import esa.egos.csts.api.operations.IOperation;
import esa.egos.csts.api.operations.IProcessData;
import esa.egos.csts.api.operations.IStop;
import esa.egos.csts.api.procedures.buffereddataprocessing.IBufferedDataProcessingInternal;
import esa.egos.csts.api.states.State;

public class Active extends State<IBufferedDataProcessingInternal> {

	public Active(IBufferedDataProcessingInternal procedure) {
		super(procedure);
	}

	@Override
	public CstsResult process(IOperation operation) {
		IBufferedDataProcessingInternal procedure = getProcedure();
		if (operation.getType() == OperationType.PROCESS_DATA || operation.getType() == OperationType.FORWARD_BUFFER) {
			List<IProcessData> received;
			if (operation.getType() == OperationType.FORWARD_BUFFER) {
				Collection<IProcessData> buffer = ((IForwardBuffer) operation).getBuffer();
				// C16: 4.7.3.2.1.4, the limit is the maximum forward buffer size,
				// not the Input Queue size
				if (buffer.size() > procedure.getMaximumForwardBufferSize().getValue()) {
					procedure.raisePeerAbort(PeerAbortDiagnostics.FORWARD_BUFFER_TOO_LARGE);
					return CstsResult.ABORTED;
				}
				received = new ArrayList<>(buffer);
			} else {
				received = Collections.singletonList((IProcessData) operation);
			}
			synchronized (this) {
				List<IProcessData> accepted = new ArrayList<>(received.size());
				for (IProcessData processData : received) {
					if (procedure.acceptProcessData(processData)) {
						accepted.add(processData);
					}
				}
				if (procedure.getDataTransferMode() == DataTransferMode.TIMELY) {
					// C17: 4.7.3.2.2.4, discard as many of the oldest as needed, not
					// as many as were received
					long free = procedure.getInputQueueSize().getValue() - procedure.getQueueSize();
					if (accepted.size() > free) {
						procedure.discardOldestUnits((int) (accepted.size() - free));
					}
				}
				procedure.queueProcessData(accepted);
			}
			if (procedure.getDataTransferMode() == DataTransferMode.COMPLETE) {
				// C17: 4.7.3.2.2.3, stop reading until a maximum forward buffer fits;
				// waiting outside the lock of this state lets production notify
				try {
					procedure.awaitQueueSpace();
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					return CstsResult.FAILURE;
				}
			}
			return CstsResult.SUCCESS;
		}
		synchronized (this) {
			if (operation.getType() == OperationType.NOTIFY) {
				// C19: the events of a derived procedure are notified as well
				return procedure.forwardInvocationToProxy(operation);
			} else if (operation.getType() == OperationType.STOP) {
				IStop stop = (IStop) operation;
				stop.setPositiveResult();
				procedure.setState(new Inactive(procedure));
				getProcedure().forwardInvocationToApplication(stop);
				return getProcedure().forwardReturnToProxy(stop);
			} else {
				procedure.raiseProtocolError();
				return CstsResult.PROTOCOL_ERROR;
			}
		}
	}

	@Override
	public boolean isActive() {
		return true;
	}

}
