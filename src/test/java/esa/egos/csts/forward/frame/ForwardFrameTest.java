package esa.egos.csts.forward.frame;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;

import com.beanit.jasn1.ber.types.BerInteger;
import com.beanit.jasn1.ber.types.BerOctetString;

import esa.egos.csts.api.CstsTestWatcher;
import esa.egos.csts.api.TestBootstrap;
import esa.egos.csts.api.diagnostics.SeqControlledDataProcDiagnosticsType;
import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.enumerations.OperationResult;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.enumerations.ProcedureRole;
import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.main.CstsProviderApi;
import esa.egos.csts.api.main.CstsUserApi;
import esa.egos.csts.api.main.ICstsApi;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.operations.IAcknowledgedOperation;
import esa.egos.csts.api.operations.IConfirmedOperation;
import esa.egos.csts.api.operations.IConfirmedProcessData;
import esa.egos.csts.api.operations.IGet;
import esa.egos.csts.api.operations.INotify;
import esa.egos.csts.api.operations.IOperation;
import esa.egos.csts.api.operations.IProcessData;
import esa.egos.csts.api.parameters.impl.ListOfParameters;
import esa.egos.csts.api.parameters.impl.QualifiedParameter;
import esa.egos.csts.api.procedures.impl.ProcedureInstanceIdentifier;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.procedures.informationquery.InformationQueryProvider;
import esa.egos.csts.api.procedures.informationquery.InformationQueryUser;
import esa.egos.csts.api.productionstatus.ProductionState;
import esa.egos.csts.api.serviceinstance.IServiceInform;
import esa.egos.csts.api.serviceinstance.IServiceInstance;
import esa.egos.csts.api.serviceinstance.impl.ServiceInstanceIdentifier;
import esa.egos.csts.api.states.service.ServiceStatus;
import esa.egos.csts.api.types.ConditionalTime;
import esa.egos.csts.api.types.Label;
import esa.egos.csts.api.types.SfwVersion;
import esa.egos.csts.api.types.Time;
import esa.egos.csts.api.diagnostics.ExecDirAcknowledgementDiagnosticType;
import esa.egos.csts.api.directives.DirectiveQualifier;
import esa.egos.csts.api.directives.DirectiveQualifierValuesType;
import esa.egos.csts.api.enumerations.DataTransferMode;
import esa.egos.csts.api.functionalresources.FunctionalResourceName;
import esa.egos.csts.api.functionalresources.FunctionalResourceType;
import esa.egos.csts.api.operations.IExecuteDirective;
import esa.egos.csts.forward.frame.procedures.BufferedFrameDataProcessingProvider;
import esa.egos.csts.forward.frame.procedures.BufferedFrameDataProcessingUser;
import esa.egos.csts.forward.frame.procedures.ForwardFrameEvents;
import esa.egos.csts.forward.frame.procedures.MasterThrowEventProvider;
import esa.egos.csts.forward.frame.procedures.MasterThrowEventUser;
import esa.egos.csts.forward.frame.procedures.FrameDiagnostic;
import esa.egos.csts.forward.frame.procedures.SequenceControlledFrameDataProcessingProvider;
import esa.egos.csts.forward.frame.procedures.SequenceControlledFrameDataProcessingUser;

/**
 * Forward Frame service (CCSDS 922.3-B-1) between a user and a provider of
 * this API, on framework B-2 (the only issue the service is defined on).
 */
public class ForwardFrameTest
{
    @Rule
    public TestRule testWatcher = new CstsTestWatcher();

    private static final long WAIT_SECONDS = 20;

    private static final ObjectIdentifier SPACECRAFT = ObjectIdentifier.of(1, 3, 112, 4, 7, 0);

    private static final ObjectIdentifier FACILITY = ObjectIdentifier.of(1, 3, 112, 4, 6, 0);

    /** TC frames of spacecraft 0x123, virtual channel 5 */
    private static final byte[] GVCID = { 0x01, 0x23, 0x14, 0x00 };

    /** AOS frames (version 2) of spacecraft 0x23, virtual channel 5 */
    private static final byte[] AOS_GVCID = { 0x48, (byte) 0xC5, 0x00, 0x00 };

    /** A functional resource type and one of its directives, for the Master Throw Event */
    private static final ObjectIdentifier FR_TYPE = ObjectIdentifier.of(1, 3, 112, 4, 4, 2, 1, 1004);

    private static final ObjectIdentifier FR_DIRECTIVE = ObjectIdentifier.of(1, 3, 112, 4, 4, 2, 1, 1004, 4, 1);

    private ICstsApi providerApi;

    private ICstsApi userApi;

    private final List<IServiceInstance> instances = new ArrayList<>();

    @BeforeClass
    public static void setUpClass() throws Exception
    {
        TestBootstrap.initCs();
    }

    @Before
    public void setUp() throws Exception
    {
        this.providerApi = new CstsProviderApi("Forward Frame Test Provider API");
        this.providerApi.initialize(new File("src/test/resources/ProviderConfig1.xml").getAbsolutePath());
        this.providerApi.start();
        this.userApi = new CstsUserApi("Forward Frame Test User API");
        this.userApi.initialize(new File("src/test/resources/UserConfig1.xml").getAbsolutePath());
        this.userApi.start();
    }

    @After
    public void tearDown() throws Exception
    {
        for (IServiceInstance si : this.instances)
        {
            if (si.getApi() == (Object) this.userApi)
            {
                this.userApi.destroyServiceInstance(si);
            }
            else
            {
                this.providerApi.destroyServiceInstance(si);
            }
        }
        this.providerApi.stop();
        this.userApi.stop();
    }

    /**
     * The input-queue-size of the START, the three frame checks with their
     * diagnostics, the data unit sequence across rejections, the counters, and
     * a reset.
     */
    @Test
    public void sequenceControlledFrames() throws Exception
    {
        Peer provider = new Peer();
        SequenceControlledFrameDataProcessingProvider scfdpProvider = scfdpProvider(provider, 1);
        Peer user = new Peer();
        SequenceControlledFrameDataProcessingUser scfdpUser = scfdpUser(user, 1);
        bind(user);

        assertEquals(CstsResult.SUCCESS, scfdpUser.requestDataProcessing(10, 5L));
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.START).getResult());
        INotify change = (INotify) user.awaitInvocation(OperationType.NOTIFY);
        assertEquals(OIDs.pDPconfigurationChange, change.getEventName().getOid());
        assertEquals(5, scfdpProvider.getInputQueueSize().getValue());

        assertProcessData(user, scfdpUser, 10, frame(GVCID, 16), OperationResult.POSITIVE, null);
        byte[] otherChannel = { 0x01, 0x23, 0x18, 0x00 };
        assertProcessData(user, scfdpUser, 11, frame(otherChannel, 16), OperationResult.NEGATIVE,
                          FrameDiagnostic.INVALID_GVCID);
        assertProcessData(user, scfdpUser, 11, frame(GVCID, 7), OperationResult.NEGATIVE, FrameDiagnostic.FRAME_TOO_SHORT);
        assertProcessData(user, scfdpUser, 11, new byte[] { 0x01, 0x23 }, OperationResult.NEGATIVE,
                          FrameDiagnostic.FRAME_TOO_SHORT);
        assertProcessData(user, scfdpUser, 11, frame(GVCID, 65), OperationResult.NEGATIVE, FrameDiagnostic.FRAME_TOO_LONG);
        // the rejections leave the expected data-unit-id at 11
        IConfirmedOperation outOfSequence = assertProcessData(user, scfdpUser, 12, frame(GVCID, 16),
                                                              OperationResult.NEGATIVE, null);
        assertEquals(SeqControlledDataProcDiagnosticsType.OUT_OF_SEQUENCE, scfdpUser.getDiagnostics().getType());
        assertEquals(11, scfdpUser.getDataUnitId());
        assertNotNull(outOfSequence);
        assertProcessData(user, scfdpUser, 11, frame(GVCID, 64), OperationResult.POSITIVE, null);
        assertEquals(12, scfdpUser.getDataUnitId());
        assertEquals(2, scfdpProvider.getNumberDataUnitsReceived());

        for (long id = 10; id <= 11; id++)
        {
            IProcessData data = scfdpProvider.fetchAndProcess();
            assertEquals(id, data.getDataUnitId());
            scfdpProvider.completeProcessing(data);
            INotify completed = (INotify) user.awaitInvocation(OperationType.NOTIFY);
            assertEquals(OIDs.pDPdataProcessingCompleted, completed.getEventName().getOid());
        }
        assertEquals(2, scfdpProvider.getNumberDataUnitsToProcessing());
        assertEquals(2, scfdpProvider.getNumberDataUnitsProcessed());

        // the configuration and the counters through the Information Query procedure
        InformationQueryUser iq = (InformationQueryUser) user.si.getProcedure(
            ProcedureInstanceIdentifier.of(ProcedureType.of(OIDs.informationQuery), ProcedureRole.SECONDARY, 0));
        ProcedureType scfdp = ProcedureType.of(OIDs.sequenceControlledFrameDataProcessing);
        assertEquals(CstsResult.SUCCESS, iq.queryInformation(ListOfParameters.of(Label.of(OIDs.pSCFDPauthorizedGvcid, scfdp),
                                                                                 Label.of(OIDs.pSCFDPgvcidBitMask, scfdp),
                                                                                 Label.of(OIDs.pSCFDPmaxFrameLen, scfdp),
                                                                                 Label.of(OIDs.pSCFDPnumberDataUnitsProcessed, scfdp))));
        IGet get = (IGet) user.awaitReturn(OperationType.GET);
        assertEquals("GET: " + get, OperationResult.POSITIVE, get.getResult());
        assertArrayEquals(GVCID, octets(get, OIDs.pSCFDPauthorizedGvcid));
        assertArrayEquals(SequenceControlledFrameDataProcessingProvider.TC_MASK, octets(get, OIDs.pSCFDPgvcidBitMask));
        assertEquals(64, integer(get, OIDs.pSCFDPmaxFrameLen));
        assertEquals(2, integer(get, OIDs.pSCFDPnumberDataUnitsProcessed));

        // reset: the sequence restarts at the first-data-unit-id of the START
        assertEquals(CstsResult.SUCCESS, scfdpUser.requestReset());
        assertEquals(OperationResult.POSITIVE, user.awaitAcknowledgement(OperationType.EXECUTE_DIRECTIVE).getResult());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.EXECUTE_DIRECTIVE).getResult());
        assertProcessData(user, scfdpUser, 10, frame(GVCID, 8), OperationResult.POSITIVE, null);

        assertEquals(CstsResult.SUCCESS, scfdpUser.endDataProcessing());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.STOP).getResult());
        // a new START starts a new sequence
        assertEquals(CstsResult.SUCCESS, scfdpUser.requestDataProcessing(100));
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.START).getResult());
        assertEquals(5, scfdpProvider.getInputQueueSize().getValue());
        assertProcessData(user, scfdpUser, 100, frame(GVCID, 8), OperationResult.POSITIVE, null);
        assertEquals(CstsResult.SUCCESS, scfdpUser.endDataProcessing());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.STOP).getResult());
        unbind(user);
    }

    /**
     * A data unit whose latest start time has passed is discarded and locks the
     * procedure; one still in time is processed; a reset unlocks the procedure
     * when production is operational.
     */
    @Test
    public void expiryLocksAndResetUnlocks() throws Exception
    {
        Peer provider = new Peer();
        SequenceControlledFrameDataProcessingProvider scfdpProvider = scfdpProvider(provider, 2);
        Peer user = new Peer();
        SequenceControlledFrameDataProcessingUser scfdpUser = scfdpUser(user, 2);
        bind(user);
        provider.si.getProductionStatus().transitionTo(ProductionState.OPERATIONAL);

        assertEquals(CstsResult.SUCCESS, scfdpUser.requestDataProcessing(0));
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.START).getResult());
        user.drainInvocations();

        Time inTime = in(Duration.ofSeconds(30));
        assertEquals(CstsResult.SUCCESS, scfdpUser.processData(0, frame(GVCID, 16), ConditionalTime.unknown(),
                                                                ConditionalTime.of(inTime), false));
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.CONFIRMED_PROCESS_DATA).getResult());
        assertEquals(CstsResult.SUCCESS, scfdpUser.processData(1, frame(GVCID, 16), ConditionalTime.unknown(),
                                                                ConditionalTime.of(in(Duration.ofMillis(800))), false));
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.CONFIRMED_PROCESS_DATA).getResult());

        // in time: processed (C7, the reversed test discarded it)
        IProcessData first = scfdpProvider.fetchAndProcess();
        assertNotNull("in time, not expired", first);
        assertEquals(0, first.getDataUnitId());
        scfdpProvider.completeProcessing(first);

        // the latest start time of data unit 1 passes while it waits
        Thread.sleep(1500);
        assertNull("expired", scfdpProvider.fetchAndProcess());
        INotify expired = (INotify) user.awaitInvocation(OperationType.NOTIFY);
        assertEquals(OIDs.pSCDPexpired, expired.getEventName().getOid());
        assertEquals(1, scfdpProvider.getNumberDataUnitsToProcessing());

        // locked
        IConfirmedOperation locked = assertProcessData(user, scfdpUser, 3, frame(GVCID, 16), OperationResult.NEGATIVE, null);
        assertNotNull(locked);
        assertEquals(SeqControlledDataProcDiagnosticsType.SERVICE_INSTANCE_LOCKED, scfdpUser.getDiagnostics().getType());

        // reset while production is operational does not wait for a change to operational
        assertEquals(CstsResult.SUCCESS, scfdpUser.requestReset());
        assertEquals(OperationResult.POSITIVE, user.awaitAcknowledgement(OperationType.EXECUTE_DIRECTIVE).getResult());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.EXECUTE_DIRECTIVE).getResult());
        assertProcessData(user, scfdpUser, 0, frame(GVCID, 16), OperationResult.POSITIVE, null);

        // a data unit that arrives after its latest start time is refused (C10)
        assertEquals(CstsResult.SUCCESS, scfdpUser.processData(1, frame(GVCID, 16), ConditionalTime.unknown(),
                                                                ConditionalTime.of(in(Duration.ofSeconds(-1))), false));
        assertEquals(OperationResult.NEGATIVE, user.awaitReturn(OperationType.CONFIRMED_PROCESS_DATA).getResult());
        assertEquals(SeqControlledDataProcDiagnosticsType.LATE_DATA, scfdpUser.getDiagnostics().getType());

        assertEquals(CstsResult.SUCCESS, scfdpUser.endDataProcessing());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.STOP).getResult());
        unbind(user);
    }

    /**
     * Timely transfer mode: the parameters of the START, the frames discarded
     * with their event, a forward buffer, and the oldest frames discarded when
     * the Input Queue overflows.
     */
    @Test
    public void bufferedFramesTimely() throws Exception
    {
        Peer provider = new Peer();
        BufferedFrameDataProcessingProvider bfdpProvider = bfdpProvider(provider, 3, DataTransferMode.TIMELY);
        Peer user = new Peer();
        BufferedFrameDataProcessingUser bfdpUser = bfdpUser(user, 3);
        bind(user);

        assertEquals(CstsResult.SUCCESS, bfdpUser.requestDataProcessing(6L, 3L, null));
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.START).getResult());
        INotify change = (INotify) user.awaitInvocation(OperationType.NOTIFY);
        assertEquals(OIDs.pDPconfigurationChange, change.getEventName().getOid());
        assertEquals(3, change.getEventValue().getQualifiedValues().size());
        assertEquals(6, bfdpProvider.getInputQueueSize().getValue());
        assertEquals(3, bfdpProvider.getMaximumForwardBufferSize().getValue());
        assertEquals(0, bfdpProvider.getProcessingLatencyLimit().getValue());

        assertEquals(CstsResult.SUCCESS, bfdpUser.processData(1, aosFrame(AOS_GVCID, 16), false));
        assertEquals(CstsResult.SUCCESS, bfdpUser.processData(2, aosFrame(new byte[] { 0x48, (byte) 0xC6 }, 16), false));
        assertDiscarded(user, FrameDiagnostic.INVALID_GVCID, 2);
        assertEquals(CstsResult.SUCCESS, bfdpUser.processData(3, aosFrame(AOS_GVCID, 7), false));
        assertDiscarded(user, FrameDiagnostic.FRAME_TOO_SHORT, 3);
        assertEquals(CstsResult.SUCCESS, bfdpUser.processBuffer(Arrays.asList(4L, 5L, 6L),
                                                                 Arrays.asList(aosFrame(AOS_GVCID, 8), aosFrame(AOS_GVCID, 64),
                                                                               aosFrame(AOS_GVCID, 65)),
                                                                 Arrays.asList(false, false, false)));
        assertDiscarded(user, FrameDiagnostic.FRAME_TOO_LONG, 6);
        awaitValue(3, bfdpProvider::getNumberDataUnitsReceived);
        awaitValue(3, bfdpProvider::getQueueSize);

        IProcessData first = bfdpProvider.fetchAndProcess();
        assertEquals(1, first.getDataUnitId());
        bfdpProvider.completeProcessing(first);
        assertEquals(1, bfdpProvider.getNumberDataUnitsToProcessing());
        assertEquals(1, bfdpProvider.getNumberDataUnitsProcessed());

        // 4 and 5 queued; 3 more fit into 6, the next 3 push out the 2 oldest
        // (C17: only as many as needed, and each buffer queued once, C16)
        sendBuffer(bfdpUser, 7, 3);
        awaitValue(6, bfdpProvider::getNumberDataUnitsReceived);
        awaitValue(5, bfdpProvider::getQueueSize);
        sendBuffer(bfdpUser, 10, 3);
        awaitValue(9, bfdpProvider::getNumberDataUnitsReceived);
        awaitValue(6, bfdpProvider::getQueueSize);
        for (long id = 7; id <= 12; id++)
        {
            assertEquals(id, bfdpProvider.fetchAndProcess().getDataUnitId());
        }
        assertEquals(7, bfdpProvider.getNumberDataUnitsToProcessing());

        assertEquals(CstsResult.SUCCESS, bfdpUser.endDataProcessing());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.STOP).getResult());
        unbind(user);
    }

    /**
     * Complete transfer mode: the provider stops reading while a maximum forward
     * buffer does not fit, and production can still report completed data
     * units meanwhile (C17).
     */
    @Test
    public void bufferedFramesComplete() throws Exception
    {
        Peer provider = new Peer();
        BufferedFrameDataProcessingProvider bfdpProvider = bfdpProvider(provider, 4, DataTransferMode.COMPLETE);
        Peer user = new Peer();
        BufferedFrameDataProcessingUser bfdpUser = bfdpUser(user, 4);
        bind(user);
        assertEquals(CstsResult.SUCCESS, bfdpUser.requestDataProcessing());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.START).getResult());

        // input queue 4, maximum forward buffer 2: reading stops after the third
        for (long id = 1; id <= 4; id++)
        {
            assertEquals(CstsResult.SUCCESS, bfdpUser.processData(id, aosFrame(AOS_GVCID, 16), true));
        }
        awaitValue(3, bfdpProvider::getNumberDataUnitsReceived);
        Thread.sleep(300);
        assertEquals("reading stopped", 3, bfdpProvider.getNumberDataUnitsReceived());

        IProcessData first = bfdpProvider.fetchAndProcess();
        awaitValue(4, bfdpProvider::getNumberDataUnitsReceived);
        bfdpProvider.completeProcessing(first);
        INotify completed = (INotify) user.awaitInvocation(OperationType.NOTIFY);
        assertEquals(OIDs.pDPdataProcessingCompleted, completed.getEventName().getOid());
        for (long id = 2; id <= 4; id++)
        {
            IProcessData data = bfdpProvider.fetchAndProcess();
            assertEquals(id, data.getDataUnitId());
            bfdpProvider.completeProcessing(data);
            user.awaitInvocation(OperationType.NOTIFY);
        }
        assertEquals(4, bfdpProvider.getNumberDataUnitsProcessed());

        assertEquals(CstsResult.SUCCESS, bfdpUser.endDataProcessing());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.STOP).getResult());
        unbind(user);
    }

    /**
     * Master Throw Event: refused while disabled and for procedures of the
     * service; a directive for a functional resource reaches the application.
     */
    @Test
    public void masterThrowEvent() throws Exception
    {
        FunctionalResourceName resource = FunctionalResourceName.of(FunctionalResourceType.of(FR_TYPE), 1);
        for (boolean enabled : new boolean[] { false, true })
        {
            int instance = enabled ? 6 : 5;
            Peer provider = new Peer();
            MasterThrowEventProvider mteProvider = mteProvider(provider, instance, enabled);
            assertEquals(enabled, mteProvider.isMasterThrowEventEnabled());
            Peer user = new Peer();
            MasterThrowEventUser mteUser = mteUser(user, instance);
            bind(user);

            assertEquals(CstsResult.SUCCESS,
                         mteUser.requestExecution(FR_DIRECTIVE,
                                                  new DirectiveQualifier(resource, DirectiveQualifierValuesType.NO_QUALIFIER_VALUES)));
            if (!enabled)
            {
                IExecuteDirective ack = (IExecuteDirective) user.awaitAcknowledgement(OperationType.EXECUTE_DIRECTIVE);
                assertEquals(OperationResult.NEGATIVE, ack.getResult());
                assertTrue("master throw event disabled", MasterThrowEventUser.isMasterThrowEventDisabled(ack));
                assertTrue("the application does not see it", provider.noInvocation(OperationType.EXECUTE_DIRECTIVE));
                unbind(user);
                continue;
            }
            // reaches the application, which checks and performs it
            IExecuteDirective directive = (IExecuteDirective) provider.awaitInvocation(OperationType.EXECUTE_DIRECTIVE);
            assertEquals(FR_DIRECTIVE, directive.getDirectiveIdentifier());
            assertEquals(resource.getType(), directive.getDirectiveQualifier().getFunctionalResourceName().getType());
            assertEquals(1, directive.getDirectiveQualifier().getFunctionalResourceName().getInstanceNumber());
            mteProvider.acknowledgeDirective(directive);
            IExecuteDirective ack = (IExecuteDirective) user.awaitAcknowledgement(OperationType.EXECUTE_DIRECTIVE);
            assertEquals(OperationResult.POSITIVE, ack.getResult());
            mteProvider.actionCompletedSuccesfully(directive);
            assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.EXECUTE_DIRECTIVE).getResult());

            // a directive for a procedure of the service: 'unknown directive' (6.5.4)
            ProcedureInstanceIdentifier scfdp = ProcedureInstanceIdentifier.of(
                ProcedureType.of(OIDs.sequenceControlledFrameDataProcessing), ProcedureRole.PRIME, 0);
            assertEquals(CstsResult.SUCCESS,
                         mteUser.requestExecution(OIDs.pSCDPresetDirective,
                                                  new DirectiveQualifier(scfdp, DirectiveQualifierValuesType.NO_QUALIFIER_VALUES)));
            IExecuteDirective refused = (IExecuteDirective) user.awaitAcknowledgement(OperationType.EXECUTE_DIRECTIVE);
            assertEquals(OperationResult.NEGATIVE, refused.getResult());
            assertEquals(ExecDirAcknowledgementDiagnosticType.UNKNOWN_DIRECTIVE,
                         refused.getExecDirAcknowledgementDiagnostic().getType());
            unbind(user);
        }
    }

    private static void assertDiscarded(Peer user, FrameDiagnostic diagnostic, long dataUnitId) throws InterruptedException
    {
        INotify notify = (INotify) user.awaitInvocation(OperationType.NOTIFY);
        assertEquals(diagnostic, ForwardFrameEvents.frameDiagnostic(notify));
        assertEquals(dataUnitId, ForwardFrameEvents.dataUnitId(notify));
    }

    private static void sendBuffer(BufferedFrameDataProcessingUser bfdp, long firstId, int count)
    {
        List<Long> ids = new ArrayList<>();
        List<byte[]> frames = new ArrayList<>();
        List<Boolean> reports = new ArrayList<>();
        for (int i = 0; i < count; i++)
        {
            ids.add(firstId + i);
            frames.add(aosFrame(AOS_GVCID, 16));
            reports.add(false);
        }
        assertEquals(CstsResult.SUCCESS, bfdp.processBuffer(ids, frames, reports));
    }

    /**
     * Waits for a counter or the fill of the queue: the provider counts a frame when it has passed
     * the checks and queues it a moment later, so one does not imply the other at any instant.
     */
    private static void awaitValue(long expected, java.util.function.LongSupplier value) throws InterruptedException
    {
        long end = System.currentTimeMillis() + WAIT_SECONDS * 1000;
        while (value.getAsLong() != expected && System.currentTimeMillis() < end)
        {
            Thread.sleep(10);
        }
        assertEquals(expected, value.getAsLong());
    }

    /** An AOS frame of the given virtual channel: version, spacecraft and channel in the first two octets */
    private static byte[] aosFrame(byte[] gvcid, int length)
    {
        byte[] frame = new byte[length];
        System.arraycopy(gvcid, 0, frame, 0, Math.min(2, length));
        for (int i = 2; i < length; i++)
        {
            frame[i] = (byte) i;
        }
        return frame;
    }

    private static Time in(Duration duration)
    {
        return Time.of(Instant.now().plus(duration));
    }

    private static IConfirmedOperation assertProcessData(Peer user, SequenceControlledFrameDataProcessingUser scfdp, long id,
                                                         byte[] frame, OperationResult result, FrameDiagnostic diagnostic)
        throws InterruptedException
    {
        assertEquals(CstsResult.SUCCESS, scfdp.processData(id, frame, true));
        IConfirmedProcessData processData = (IConfirmedProcessData) user.awaitReturn(OperationType.CONFIRMED_PROCESS_DATA);
        assertEquals("data unit " + id + " of " + frame.length + " octets", result, processData.getResult());
        if (result == OperationResult.NEGATIVE)
        {
            assertEquals("data unit " + id + " of " + frame.length + " octets", diagnostic, scfdp.getFrameDiagnostic());
        }
        return processData;
    }

    private static byte[] frame(byte[] gvcid, int length)
    {
        byte[] frame = new byte[length];
        System.arraycopy(gvcid, 0, frame, 0, Math.min(4, length));
        if (length > 2)
        {
            // bypass flag and frame length, outside of the mask
            frame[0] |= 0x20;
            frame[2] |= (byte) (((length - 1) >> 8) & 0x03);
        }
        if (length > 3)
        {
            frame[3] = (byte) (length - 1);
        }
        return frame;
    }

    private static QualifiedParameter parameter(IGet get, ObjectIdentifier oid)
    {
        return get.getQualifiedParameters().stream().filter(p -> p.getName().getOid().equals(oid)).findFirst()
            .orElseThrow(() -> new AssertionError(oid + " not in " + get.getQualifiedParameters()));
    }

    private static EmbeddedData issue2(IGet get, ObjectIdentifier oid)
    {
        EmbeddedData value = parameter(get, oid).getQualifiedValues().get(0).getParameterValues().get(0).getExtended();
        assertNotNull(oid + " as embedded data", value);
        assertEquals(oid, value.getOid());
        return value;
    }

    private static byte[] octets(IGet get, ObjectIdentifier oid) throws Exception
    {
        BerOctetString value = new BerOctetString();
        value.decode(new ByteArrayInputStream(issue2(get, oid).getData()));
        return value.value;
    }

    private static long integer(IGet get, ObjectIdentifier oid) throws Exception
    {
        BerInteger value = new BerInteger();
        value.decode(new ByteArrayInputStream(issue2(get, oid).getData()));
        return value.longValue();
    }

    private SequenceControlledFrameDataProcessingProvider scfdpProvider(Peer peer, int instanceNumber) throws Exception
    {
        IServiceInstance si = this.providerApi.createServiceInstance(identifier(instanceNumber), 1, peer);
        peer.si = si;
        this.instances.add(si);
        SequenceControlledFrameDataProcessingProvider scfdp =
            si.createProcedure(SequenceControlledFrameDataProcessingProvider.class);
        scfdp.setRole(ProcedureRole.PRIME, 0);
        si.addProcedure(scfdp);
        scfdp.getInputQueueSize().initializeValue(3);
        scfdp.setAuthorizedGvcid(SequenceControlledFrameDataProcessingProvider.TC_MASK, GVCID);
        scfdp.setFrameLengths(8, 64);
        InformationQueryProvider iq = si.createProcedure(InformationQueryProvider.class);
        iq.setRole(ProcedureRole.SECONDARY, 0);
        si.addProcedure(iq);
        ProcedureType type = ProcedureType.of(OIDs.sequenceControlledFrameDataProcessing);
        iq.getLabelLists().initializeValue(Arrays.asList(Label.of(OIDs.pSCFDPauthorizedGvcid, type)));
        si.setPeerIdentifier("CSTS-USER");
        si.setResponderPortIdentifier("CSTS_PT1");
        si.configure();
        return scfdp;
    }

    private SequenceControlledFrameDataProcessingUser scfdpUser(Peer peer, int instanceNumber) throws Exception
    {
        IServiceInstance si = this.userApi.createServiceInstance(identifier(instanceNumber), 1, peer);
        peer.si = si;
        this.instances.add(si);
        si.setSfwVersion(SfwVersion.B2);
        SequenceControlledFrameDataProcessingUser scfdp = si.createProcedure(SequenceControlledFrameDataProcessingUser.class);
        scfdp.setRole(ProcedureRole.PRIME, 0);
        si.addProcedure(scfdp);
        InformationQueryUser iq = si.createProcedure(InformationQueryUser.class);
        iq.setRole(ProcedureRole.SECONDARY, 0);
        si.addProcedure(iq);
        si.setPeerIdentifier("CSTS-PROVIDER");
        si.setResponderPortIdentifier("CSTS_PT1");
        si.configure();
        return scfdp;
    }

    private BufferedFrameDataProcessingProvider bfdpProvider(Peer peer, int instanceNumber, DataTransferMode mode)
        throws Exception
    {
        IServiceInstance si = this.providerApi.createServiceInstance(identifier(instanceNumber), 1, peer);
        peer.si = si;
        this.instances.add(si);
        BufferedFrameDataProcessingProvider bfdp = si.createProcedure(BufferedFrameDataProcessingProvider.class);
        bfdp.setRole(ProcedureRole.PRIME, 0);
        si.addProcedure(bfdp);
        bfdp.getInputQueueSize().initializeValue(4);
        bfdp.getDataTransferModeParameter().initializeValue(mode.getCode());
        bfdp.getMaximumForwardBufferSize().initializeValue(2);
        bfdp.getProcessingLatencyLimit().initializeValue(0);
        bfdp.setAuthorizedGvcid(BufferedFrameDataProcessingProvider.AOS_MASK, AOS_GVCID);
        bfdp.setFrameLengths(8, 64);
        si.setPeerIdentifier("CSTS-USER");
        si.setResponderPortIdentifier("CSTS_PT1");
        si.configure();
        return bfdp;
    }

    private BufferedFrameDataProcessingUser bfdpUser(Peer peer, int instanceNumber) throws Exception
    {
        IServiceInstance si = this.userApi.createServiceInstance(identifier(instanceNumber), 1, peer);
        peer.si = si;
        this.instances.add(si);
        si.setSfwVersion(SfwVersion.B2);
        BufferedFrameDataProcessingUser bfdp = si.createProcedure(BufferedFrameDataProcessingUser.class);
        bfdp.setRole(ProcedureRole.PRIME, 0);
        si.addProcedure(bfdp);
        si.setPeerIdentifier("CSTS-PROVIDER");
        si.setResponderPortIdentifier("CSTS_PT1");
        si.configure();
        return bfdp;
    }

    private MasterThrowEventProvider mteProvider(Peer peer, int instanceNumber, boolean enabled) throws Exception
    {
        IServiceInstance si = this.providerApi.createServiceInstance(identifier(instanceNumber), 1, peer);
        peer.si = si;
        this.instances.add(si);
        SequenceControlledFrameDataProcessingProvider scfdp =
            si.createProcedure(SequenceControlledFrameDataProcessingProvider.class);
        scfdp.setRole(ProcedureRole.PRIME, 0);
        si.addProcedure(scfdp);
        scfdp.getInputQueueSize().initializeValue(3);
        scfdp.setAuthorizedGvcid(SequenceControlledFrameDataProcessingProvider.TC_MASK, GVCID);
        scfdp.setFrameLengths(8, 64);
        MasterThrowEventProvider mte = si.createProcedure(MasterThrowEventProvider.class);
        mte.setRole(ProcedureRole.SECONDARY, 0);
        si.addProcedure(mte);
        mte.setMasterThrowEventEnabled(enabled);
        si.setPeerIdentifier("CSTS-USER");
        si.setResponderPortIdentifier("CSTS_PT1");
        si.configure();
        return mte;
    }

    private MasterThrowEventUser mteUser(Peer peer, int instanceNumber) throws Exception
    {
        IServiceInstance si = this.userApi.createServiceInstance(identifier(instanceNumber), 1, peer);
        peer.si = si;
        this.instances.add(si);
        si.setSfwVersion(SfwVersion.B2);
        SequenceControlledFrameDataProcessingUser scfdp = si.createProcedure(SequenceControlledFrameDataProcessingUser.class);
        scfdp.setRole(ProcedureRole.PRIME, 0);
        si.addProcedure(scfdp);
        MasterThrowEventUser mte = si.createProcedure(MasterThrowEventUser.class);
        mte.setRole(ProcedureRole.SECONDARY, 0);
        si.addProcedure(mte);
        si.setPeerIdentifier("CSTS-PROVIDER");
        si.setResponderPortIdentifier("CSTS_PT1");
        si.configure();
        return mte;
    }

    private static ServiceInstanceIdentifier identifier(int instanceNumber)
    {
        return new ServiceInstanceIdentifier(SPACECRAFT, FACILITY, OIDs.forwardFrame, instanceNumber);
    }

    private static void bind(Peer user) throws InterruptedException
    {
        assertEquals(CstsResult.SUCCESS, user.si.getAssociationControlProcedure().bind());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.BIND).getResult());
        assertEquals(ServiceStatus.BOUND, user.si.getStatus());
    }

    private static void unbind(Peer user) throws InterruptedException
    {
        assertEquals(CstsResult.SUCCESS, user.si.getAssociationControlProcedure().unbind());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.UNBIND).getResult());
    }

    /** Collects what the API passes to the application */
    static final class Peer implements IServiceInform
    {
        IServiceInstance si;

        private final BlockingQueue<IOperation> invocations = new LinkedBlockingQueue<>();

        private final BlockingQueue<IAcknowledgedOperation> acknowledgements = new LinkedBlockingQueue<>();

        private final BlockingQueue<IConfirmedOperation> returns = new LinkedBlockingQueue<>();

        private volatile boolean aborted;

        @Override
        public void informOpInvocation(IOperation operation)
        {
            this.invocations.add(operation);
        }

        @Override
        public void informOpAcknowledgement(IAcknowledgedOperation operation)
        {
            this.acknowledgements.add(operation);
        }

        @Override
        public void informOpReturn(IConfirmedOperation operation)
        {
            this.returns.add(operation);
        }

        @Override
        public void protocolAbort()
        {
            this.aborted = true;
        }

        IConfirmedOperation awaitReturn(OperationType type) throws InterruptedException
        {
            IConfirmedOperation operation = this.returns.poll(WAIT_SECONDS, TimeUnit.SECONDS);
            assertNotNull("no " + type + " return" + (this.aborted ? ", protocol abort" : ""), operation);
            assertEquals("return", type, operation.getType());
            return operation;
        }

        IAcknowledgedOperation awaitAcknowledgement(OperationType type) throws InterruptedException
        {
            IAcknowledgedOperation operation = this.acknowledgements.poll(WAIT_SECONDS, TimeUnit.SECONDS);
            assertNotNull("no " + type + " acknowledgement" + (this.aborted ? ", protocol abort" : ""), operation);
            assertEquals("acknowledgement", type, operation.getType());
            return operation;
        }

        IOperation awaitInvocation(OperationType type) throws InterruptedException
        {
            IOperation operation;
            do
            {
                // a provider also learns of the BIND and UNBIND invocations
                operation = this.invocations.poll(WAIT_SECONDS, TimeUnit.SECONDS);
                assertNotNull("no " + type + " invocation" + (this.aborted ? ", protocol abort" : ""), operation);
            }
            while (type != operation.getType()
                   && (operation.getType() == OperationType.BIND || operation.getType() == OperationType.UNBIND));
            assertEquals("invocation " + operation, type, operation.getType());
            return operation;
        }

        void drainInvocations()
        {
            this.invocations.clear();
        }

        boolean noInvocation(OperationType type)
        {
            return this.invocations.stream().noneMatch(operation -> operation.getType() == type);
        }
    }
}
