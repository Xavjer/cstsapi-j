package esa.egos.csts.api.procedures.buffereddataprocessing;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collection;
import java.util.Map;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

import com.beanit.jasn1.ber.ReverseByteArrayOutputStream;

import esa.egos.csts.api.states.State;
import esa.egos.csts.api.procedures.IStatefulProcedureInternal;
import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.enumerations.DataTransferMode;
import esa.egos.csts.api.enumerations.EventValueType;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.events.EventValue;
import esa.egos.csts.api.events.IEvent;
import esa.egos.csts.api.exceptions.ConfigException;
import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.operations.IForwardBuffer;
import esa.egos.csts.api.operations.INotify;
import esa.egos.csts.api.operations.IOperation;
import esa.egos.csts.api.operations.IProcessData;
import esa.egos.csts.api.operations.IStart;
import esa.egos.csts.api.operations.IStop;
import esa.egos.csts.api.operations.impl.ForwardBuffer;
import esa.egos.csts.api.parameters.IConfigurationParameter;
import esa.egos.csts.api.parameters.impl.IntegerConfigurationParameter;
import esa.egos.csts.api.procedures.dataprocessing.AbstractDataProcessing;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.types.Time;
import esa.egos.csts.api.types.SfwVersion;

public abstract class AbstractBufferedDataProcessing extends AbstractDataProcessing implements IBufferedDataProcessingInternal {

	private static final ProcedureType TYPE = ProcedureType.of(OIDs.bufferedDataProcessing);

	// started by the thread of the association, cancelled by production and by
	// the timer thread (C18)
	private Map<IProcessData, ScheduledFuture<?>> latencyTimers;
	private ScheduledExecutorService executorService;

	/** Waits and wakes for space on the Input Queue in complete transfer mode (C17) */
	private final Object queueSpace = new Object();

	private volatile boolean terminated;
	
	// set by user
	private IForwardBuffer forwardBuffer;
	
	private final BufferedDataProcessingCodec codec;

	public AbstractBufferedDataProcessing() {
		latencyTimers = new ConcurrentHashMap<>();
		executorService = Executors.newSingleThreadScheduledExecutor();
		codec = new BufferedDataProcessingCodec(this);
	}
	
	@Override
	public byte[] encodeOperation(IOperation operation, boolean isInvoke) throws IOException {
		return codec.encodeOperation(operation, isInvoke);
	}
	
	@Override
	public IOperation decodeOperation(byte[] encodedPdu) throws IOException {
		return codec.decodeOperation(encodedPdu);
	}

	@Override
	public ProcedureType getType() {
		return TYPE;
	}

	@Override
	protected void initOperationTypes() {
		super.initOperationTypes();
		addSupportedOperationType(OperationType.FORWARD_BUFFER);
	}

	@Override
	public void terminate() {
		forwardBuffer = createForwardBuffer();
		latencyTimers.values().forEach(t -> t.cancel(true));
		latencyTimers = new ConcurrentHashMap<>();
		terminated = true;
		queueSpaceChanged();
		executorService.shutdownNow();
		executorService = Executors.newSingleThreadScheduledExecutor();
		forwardBuffer.getBuffer().clear();
		initializeState();
		super.terminate();
	}

	protected IForwardBuffer createForwardBuffer() {
		IForwardBuffer forwardBuffer = new ForwardBuffer();
		forwardBuffer.setProcedureInstanceIdentifier(getProcedureInstanceIdentifier());
		try {
			forwardBuffer.setServiceInstanceIdentifier(getServiceInstance().getServiceInstanceIdentifier());
		} catch (ConfigException e) {
			LOGGER.log(Level.CONFIG, "Could not create RETURN BUFFER operation.", e);
			return null;
		}
		return forwardBuffer;
	}
	
	protected IForwardBuffer getForwardBuffer() {
		return forwardBuffer;
	}
	
	protected void setForwardBuffer(IForwardBuffer forwardBuffer) {
		this.forwardBuffer = forwardBuffer;
	}
	
	@Override
	public DataTransferMode getDataTransferMode() {
		long code = ((IntegerConfigurationParameter) getConfigurationParameter(OIDs.pBDPdataTransferMode)).getValue();
		return DataTransferMode.getDataTransferModeByCode(code);
	}
	
	@Override
	public IntegerConfigurationParameter getDataTransferModeParameter() {
		return (IntegerConfigurationParameter) getConfigurationParameter(OIDs.pBDPdataTransferMode);
	}

	@Override
	public IntegerConfigurationParameter getMaximumForwardBufferSize() {
		return (IntegerConfigurationParameter) getConfigurationParameter(OIDs.pBDPmaxForwardBufferSize);
	}

	@Override
	public IntegerConfigurationParameter getProcessingLatencyLimit() {
		return (IntegerConfigurationParameter) getConfigurationParameter(OIDs.pBDPprocessingLatencyLimit);
	}

	@Override
	public CstsResult requestDataProcessing() {
		IStart start = createStart();
		return forwardInvocationToProxy(start);
	}
	
	@Override
	public CstsResult endDataProcessing() {
		IStop stop = createStop();
		return forwardInvocationToProxy(stop);
	}
	
	@Override
	public CstsResult processData(long dataUnitId, byte[] data, boolean produceReport) {
		IProcessData processData = createProcessData();
		processData.setDataUnitId(dataUnitId);
		processData.setData(data);
		setProduceReport(produceReport);
		processData.setInvocationExtension(encodeProcessDataInvocationExtension());
		return forwardInvocationToProxy(processData);
	}
	
	@Override
	public CstsResult processData(long dataUnitId, EmbeddedData embeddedData, boolean produceReport) {
		IProcessData processData = createProcessData();
		processData.setDataUnitId(dataUnitId);
		processData.setEmbeddedData(embeddedData);
		setProduceReport(produceReport);
		processData.setInvocationExtension(encodeProcessDataInvocationExtension());
		return forwardInvocationToProxy(processData);
	}
	
	@Override
	public CstsResult processBuffer(List<Long> dataUnitIds, List<byte[]> data, List<Boolean> produceReports) {
		if (dataUnitIds.size() != data.size() || dataUnitIds.size() != produceReports.size()) {
			return CstsResult.FAILURE;
		}
		IForwardBuffer forwardBuffer = createForwardBuffer();
		int i = 0;
		for (Long l : dataUnitIds) {
			IProcessData processData = createProcessData();
			processData.setDataUnitId(l);
			processData.setData(data.get(i));
			setProduceReport(produceReports.get(i++));
			processData.setInvocationExtension(encodeProcessDataInvocationExtension());
			forwardBuffer.getBuffer().add(processData);
		}
		return forwardInvocationToProxy(forwardBuffer);
	}
	
	@Override
	public CstsResult processEmbeddedBuffer(List<Long> dataUnitIds, List<EmbeddedData> embeddedData, List<Boolean> produceReports) {
		if (dataUnitIds.size() != embeddedData.size() || dataUnitIds.size() != embeddedData.size()) {
			return CstsResult.FAILURE;
		}
		IForwardBuffer forwardBuffer = createForwardBuffer();
		int i = 0;
		for (Long l : dataUnitIds) {
			IProcessData processData = createProcessData();
			processData.setDataUnitId(l);
			processData.setEmbeddedData(embeddedData.get(i));
			setProduceReport(produceReports.get(i++));
			processData.setInvocationExtension(encodeProcessDataInvocationExtension());
			forwardBuffer.getBuffer().add(processData);
		}
		return forwardInvocationToProxy(forwardBuffer);
	}
	
	@Override
	public void awaitQueueSpace() throws InterruptedException {
		// C17: 4.7.3.2.2.3, reading stops while the Input Queue cannot take a
		// forward buffer of maximum size; the former semaphore was never released
		synchronized (queueSpace) {
			// an empty queue that still cannot take a maximum forward buffer is a
			// configuration against 4.7.3.2.1.3; reading goes on then
			while (!terminated && getState().isActive() && isDataQueued() && !isSufficientSpaceAvailable()) {
				queueSpace.wait();
			}
		}
	}

	/**
	 * A data unit left the Input Queue, or the procedure stopped: a reading
	 * suspended in complete transfer mode checks again.
	 */
	protected void queueSpaceChanged() {
		synchronized (queueSpace) {
			queueSpace.notifyAll();
		}
	}

	@Override
	public void setState(State<? extends IStatefulProcedureInternal> state) {
		super.setState(state);
		queueSpaceChanged();
	}

	private void cancelLatencyTimer(IProcessData processData) {
		// C18: a data unit without a timer (complete mode, latency limit zero,
		// queued before a change) has nothing to cancel
		if (processData != null) {
			ScheduledFuture<?> timer = latencyTimers.remove(processData);
			if (timer != null) {
				timer.cancel(false);
			}
		}
	}
	
	@Override
	protected IProcessData fetch() {
		IProcessData processData = super.fetch();
		cancelLatencyTimer(processData);
		queueSpaceChanged();
		return processData;
	}

	@Override
	protected IProcessData fetchBlocking() throws InterruptedException {
		IProcessData processData = super.fetchBlocking();
		cancelLatencyTimer(processData);
		queueSpaceChanged();
		return processData;
	}

	@Override
	public IProcessData fetchAndProcess() {
		IProcessData processData = super.fetchAndProcess();
		cancelLatencyTimer(processData);
		queueSpaceChanged();
		return processData;
	}

	@Override
	public IProcessData fetchAndProcessBlocking() throws InterruptedException {
		IProcessData processData = super.fetchAndProcessBlocking();
		cancelLatencyTimer(processData);
		queueSpaceChanged();
		return processData;
	}

	@Override
	public void removeFromQueue(IProcessData processData) {
		cancelLatencyTimer(processData);
		super.removeFromQueue(processData);
		queueSpaceChanged();
	}

	private void delayedRemoval(IProcessData processData) {
		// 4.7.3.2.2.11: discarded if processing has not started when the timer expires
		latencyTimers.put(processData, executorService.schedule(() -> removeFromQueue(processData),
				getProcessingLatencyLimit().getValue(), TimeUnit.MILLISECONDS));
	}

	@Override
	public void queueProcessData(IProcessData processData) {
		if (getDataTransferMode() == DataTransferMode.TIMELY && getProcessingLatencyLimit().getValue() != 0) {
			delayedRemoval(processData);
		}
		super.queueProcessData(processData);
	}

	@Override
	public void queueProcessData(Collection<IProcessData> buffer) {
		if (getDataTransferMode() == DataTransferMode.TIMELY && getProcessingLatencyLimit().getValue() != 0) {
			buffer.forEach(p -> delayedRemoval(p));
		}
		super.queueProcessData(buffer);
	}

	@Override
	public boolean isSufficientSpaceAvailable() {
		return isSufficientSpaceAvailable(getMaximumForwardBufferSize().getValue());
	}
	
	@Override
	public boolean isSufficientSpaceAvailable(long size) {
		long currentSpace = getInputQueueSize().getValue() - getQueueSize();
		return currentSpace >= size;
	}
	
	@Override
	public void discardOldestUnit() {
		discardOldestUnits(1);
	}
	
	@Override
	public void discardOldestUnits(int size) {
		for (int i = 0; i < size && isDataQueued(); i++) {
			discarded(fetch());
		}
	}

	/**
	 * A data unit left the Input Queue without being processed (timely mode,
	 * the queue overflowed). Derived procedures that count queued data units
	 * override it.
	 * 
	 * @param processData the discarded PROCESS-DATA invocation
	 */
	protected void discarded(IProcessData processData) {
		// nothing by default
	}

	@Override
	public boolean acceptProcessData(IProcessData processData) {
		// a derived procedure checks the data unit here, see 922.3-B-1 5.5.3
		return true;
	}
	
	@Override
	protected void processConfigurationChange(IConfigurationParameter parameter) {

		IEvent event = getEvent(OIDs.pDPconfigurationChange);

		EventValue eventValue = new EventValue(EventValueType.QUALIFIED_VALUES);
		eventValue.getQualifiedValues().add(getMaximumForwardBufferSize().toQualifiedValues());
		eventValue.getQualifiedValues().add(getInputQueueSize().toQualifiedValues());
		eventValue.getQualifiedValues().add(getProcessingLatencyLimit().toQualifiedValues());
		event.fire(eventValue, Time.now());

		INotify notify = createNotify();
		notify.setEventName(event.getName());
		notify.setEventValue(event.getValue());
		notify.setEventTime(event.getTime());
		// C19: the Data Processing extension of every NOTIFY (921.1-B-2, 4.6.4.2.2)
		notify.setInvocationExtension(encodeNotifyInvocationExtension(false));

		getState().process(notify);
	}
}
