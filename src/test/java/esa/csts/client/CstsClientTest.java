package esa.csts.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;

import esa.egos.csts.api.CstsTestWatcher;
import esa.egos.csts.api.TestBootstrap;
import esa.egos.csts.api.diagnostics.BindDiagnostic;
import esa.egos.csts.api.diagnostics.PeerAbortDiagnostics;
import esa.egos.csts.api.diagnostics.SeqControlledDataProcDiagnostics;
import esa.egos.csts.api.diagnostics.SeqControlledDataProcDiagnosticsType;
import esa.egos.csts.api.directives.DirectiveQualifier;
import esa.egos.csts.api.directives.DirectiveQualifierValuesType;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.enumerations.ProcedureRole;
import esa.egos.csts.api.functionalresources.FunctionalResourceName;
import esa.egos.csts.api.functionalresources.FunctionalResourceType;
import esa.egos.csts.api.main.CstsProviderApi;
import esa.egos.csts.api.main.ICstsApi;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.operations.IAcknowledgedOperation;
import esa.egos.csts.api.operations.IConfirmedOperation;
import esa.egos.csts.api.operations.IExecuteDirective;
import esa.egos.csts.api.operations.IOperation;
import esa.egos.csts.api.operations.IProcessData;
import esa.egos.csts.api.parameters.impl.ListOfParameters;
import esa.egos.csts.api.parameters.impl.QualifiedParameter;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.procedures.informationquery.InformationQueryProvider;
import esa.egos.csts.api.serviceinstance.IServiceInform;
import esa.egos.csts.api.serviceinstance.IServiceInstance;
import esa.egos.csts.api.serviceinstance.impl.ServiceInstanceIdentifier;
import esa.egos.csts.api.types.Label;
import esa.egos.csts.forward.frame.procedures.FrameDiagnostic;
import esa.egos.csts.forward.frame.procedures.MasterThrowEventProvider;
import esa.egos.csts.forward.frame.procedures.SequenceControlledFrameDataProcessingProvider;
import esa.egos.csts.sim.impl.prv.MdCollection;
import esa.egos.csts.sim.impl.prv.MdCstsSiProvider;
import esa.egos.csts.sim.impl.prv.MdCstsSiProviderConfig;
import esa.egos.csts.tracking.data.procedures.BufferedTrackingDataMessageDeliveryProvider;
import esa.egos.csts.tracking.data.procedures.TrackingDataType;
import esa.egos.proxy.xml.UserConfig;

/**
 * The client of the user side against the provider side of the API, in one process: configuration
 * in code, futures, listeners, the diagnostics of rejections and the numbering of frames.
 */
public class CstsClientTest
{
    @Rule
    public TestRule testWatcher = new CstsTestWatcher();

    private static final long WAIT_SECONDS = 20;

    private static final ObjectIdentifier SPACECRAFT = ObjectIdentifier.of(1, 3, 112, 4, 7, 0);

    private static final ObjectIdentifier FACILITY = ObjectIdentifier.of(1, 3, 112, 4, 6, 0);

    /** TC frames of spacecraft 0x123, virtual channel 5 */
    private static final byte[] GVCID = { 0x01, 0x23, 0x14, 0x00 };

    private static final ObjectIdentifier FR_DIRECTIVE = ObjectIdentifier.of(1, 3, 112, 4, 4, 2, 1, 1004, 4, 1);

    private static final String HEADER = "CCSDS_TDM_VERS = 1.0\nCREATION_DATE = 2007-075T11:42:28.000\nORIGINATOR = JPL\n";

    private static final String SEGMENT = "DATA_START\nTRANSMIT_FREQ_1 = 2007-075T11:50:43.000 7180064367.3536\nDATA_STOP\n";

    private ICstsApi providerApi;

    private CstsUser user;

    private final List<IServiceInstance> providerInstances = new ArrayList<>();

    private final ExecutorService providerApplication = Executors.newCachedThreadPool();

    @BeforeClass
    public static void setUpClass() throws Exception
    {
        TestBootstrap.initCs();
    }

    @Before
    public void setUp() throws Exception
    {
        this.providerApi = new CstsProviderApi("Client Test Provider API");
        this.providerApi.initialize(new File("src/test/resources/ProviderConfig1.xml").getAbsolutePath());
        this.providerApi.start();
        this.user = CstsUser.start(config());
    }

    @After
    public void tearDown() throws Exception
    {
        this.user.close();
        this.providerApplication.shutdownNow();
        for (IServiceInstance si : this.providerInstances)
        {
            this.providerApi.destroyServiceInstance(si);
        }
        this.providerApi.stop();
    }

    private static CstsConfig config()
    {
        return CstsConfig.builder("CSTS-USER").localPassword("ffdf01449809e4e5e677818892")
            .peer(new CstsPeer("CSTS-PROVIDER", "000102030405060708090a0b0c0d0e0f", CstsPeer.Authentication.NONE))
            .port(CstsPort.of("CSTS_PT1", "127.0.0.1", 5018)).build();
    }

    private static InstanceConfig instance(int number, int version)
    {
        return InstanceConfig.of(SPACECRAFT, FACILITY, number, "CSTS-PROVIDER", "CSTS_PT1", version);
    }

    /** The configuration the client writes is valid for the API and holds what was given. */
    @Test
    public void configurationInCode() throws Exception
    {
        CstsConfig config = CstsConfig.builder("MCS & \"ops\"")
            .peer(new CstsPeer("STATION", "0a0b", CstsPeer.Authentication.BIND))
            .port(new CstsPort("MD_PORT", "station.example", 5100, Duration.ofSeconds(25), 4))
            .services(CstsConfig.MONITORED_DATA).build();
        String xml = config.toXml();
        assertTrue(UserConfig.validate(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
        UserConfig loaded = UserConfig.load(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        assertNotNull(loaded);
        assertEquals("MCS & \"ops\"", loaded.getLocalId());
        assertEquals(1, loaded.getRemotePeerList().size());
        assertEquals("STATION", loaded.getRemotePeerList().get(0).getId());
        assertEquals(1, loaded.getForeignLogicalPortList().size());
        assertEquals("MD_PORT", loaded.getForeignLogicalPortList().get(0).getName());
        assertEquals(1, loaded.getServiceTypeList().size());

        try
        {
            new CstsPeer("STATION", "", CstsPeer.Authentication.ALL);
            fail("authentication without a password");
        }
        catch (IllegalArgumentException expected)
        {
            // refused
        }
        try
        {
            this.user.forwardFrame(InstanceConfig.of(SPACECRAFT, FACILITY, 1, "UNKNOWN", "CSTS_PT1", 1));
            fail("a peer that is not configured");
        }
        catch (IllegalArgumentException expected)
        {
            assertTrue(expected.getMessage(), expected.getMessage().contains("UNKNOWN"));
        }
    }

    /**
     * Frames with their data-unit-ids, a rejected frame with its frame diagnostic, frames on their way
     * behind it rejected out of sequence and numbering that continues where the provider expects,
     * the 'processing completed' notifications, a query, a reset, and a directive through the Master
     * Throw Event procedure.
     */
    @Test
    public void forwardFrames() throws Exception
    {
        Provider provider = new Provider();
        SequenceControlledFrameDataProcessingProvider frames = forwardFrameProvider(provider, 21);
        BlockingQueue<Notification> notifications = new LinkedBlockingQueue<>();
        try (ForwardFrameUser ff = this.user.forwardFrame(instance(21, 1)))
        {
            ff.onNotification(notifications::add);
            // refused by this side: not bound
            CstsException notBound = failure(ff.start(0));
            assertFalse(notBound.detail().isPresent());

            await(ff.bind());
            assertEquals(InstanceState.BOUND, ff.state());
            await(ff.start(10, 5L));
            assertEquals(OIDs.pDPconfigurationChange, awaitNotification(notifications).event());

            assertEquals(Long.valueOf(10), await(ff.send(frame(GVCID, 16))));
            // rejected: another virtual channel; the next frame was sent before the return came
            CompletableFuture<Long> invalid = ff.send(frame(new byte[] { 0x01, 0x23, 0x18, 0x00 }, 16));
            CompletableFuture<Long> behind = ff.send(frame(GVCID, 16));
            assertEquals(FrameDiagnostic.INVALID_GVCID, failure(invalid).detail(FrameDiagnostic.class).orElseThrow());
            SeqControlledDataProcDiagnostics outOfSequence =
                failure(behind).detail(SeqControlledDataProcDiagnostics.class).orElseThrow();
            assertEquals(SeqControlledDataProcDiagnosticsType.OUT_OF_SEQUENCE, outOfSequence.getType());
            assertEquals(11, ff.nextDataUnitId());
            assertEquals(Long.valueOf(11), await(ff.send(frame(GVCID, 64))));

            // pipelined: each frame leaves with its id, in order
            List<CompletableFuture<Long>> sent = new ArrayList<>();
            for (int i = 0; i < 3; i++)
            {
                sent.add(ff.send(frame(GVCID, 8 + i), false));
            }
            for (int i = 0; i < sent.size(); i++)
            {
                assertEquals(Long.valueOf(12 + i), await(sent.get(i)));
            }

            // the provider processes them; 10 and 11 were sent with a report
            for (long id = 10; id <= 14; id++)
            {
                IProcessData data = frames.fetchAndProcess();
                assertEquals(id, data.getDataUnitId());
                frames.completeProcessing(data);
            }
            for (long id = 10; id <= 11; id++)
            {
                Notification completed = awaitNotification(notifications);
                assertEquals(OIDs.pDPdataProcessingCompleted, completed.event());
                assertEquals(id, completed.dataUnitId().orElseThrow());
            }

            List<QualifiedParameter> gvcid = await(ff.query(ListOfParameters.of(
                Label.of(OIDs.pSCFDPauthorizedGvcid, ProcedureType.of(OIDs.sequenceControlledFrameDataProcessing)))));
            assertEquals(1, gvcid.size());
            assertEquals(OIDs.pSCFDPauthorizedGvcid, gvcid.get(0).getName().getOid());

            await(ff.reset());
            assertEquals(10, ff.nextDataUnitId());
            assertEquals(Long.valueOf(10), await(ff.send(frame(GVCID, 8), false)));

            FunctionalResourceName resource =
                FunctionalResourceName.of(FunctionalResourceType.of(ObjectIdentifier.of(1, 3, 112, 4, 4, 2, 1, 1004)), 1);
            await(ff.throwEvent(FR_DIRECTIVE,
                                new DirectiveQualifier(resource, DirectiveQualifierValuesType.NO_QUALIFIER_VALUES)));
            IExecuteDirective performed = provider.directives.poll(WAIT_SECONDS, TimeUnit.SECONDS);
            assertNotNull("the provider did not get the directive", performed);
            assertEquals(FR_DIRECTIVE, performed.getDirectiveIdentifier());

            await(ff.stop());
            await(ff.unbind());
            assertEquals(InstanceState.UNBOUND, ff.state());
        }
    }

    /** The provider ends the association: the listener learns it and the waiting operations fail. */
    @Test
    public void peerAbortOfTheProvider() throws Exception
    {
        Provider provider = new Provider();
        provider.holdDirectives = true;
        forwardFrameProvider(provider, 22);
        BlockingQueue<AssociationEvent> events = new LinkedBlockingQueue<>();
        try (ForwardFrameUser ff = this.user.forwardFrame(instance(22, 1)))
        {
            ff.onAssociationEvent(events::add);
            await(ff.bind());
            FunctionalResourceName resource =
                FunctionalResourceName.of(FunctionalResourceType.of(ObjectIdentifier.of(1, 3, 112, 4, 4, 2, 1, 1004)), 1);
            CompletableFuture<Void> directive =
                ff.throwEvent(FR_DIRECTIVE, new DirectiveQualifier(resource, DirectiveQualifierValuesType.NO_QUALIFIER_VALUES));
            assertNotNull(provider.directives.poll(WAIT_SECONDS, TimeUnit.SECONDS));

            provider.si.getAssociationControlProcedure().abort(PeerAbortDiagnostics.OTHER_REASON);
            AssociationEvent event = events.poll(WAIT_SECONDS, TimeUnit.SECONDS);
            assertNotNull("no association event", event);
            assertEquals(AssociationEvent.Kind.PEER_ABORT, event.kind());
            assertEquals(PeerAbortDiagnostics.OTHER_REASON, event.diagnostic());
            assertEquals(InstanceState.UNBOUND, ff.state());
            assertEquals("EXECUTE_DIRECTIVE", failure(directive).operation());

            // and a new association works
            await(ff.bind());
            await(ff.unbind());
        }
    }

    /** BIND of a service instance the provider does not have. */
    @Test
    public void bindRejected() throws Exception
    {
        forwardFrameProvider(new Provider(), 23);
        try (ForwardFrameUser ff = this.user.forwardFrame(instance(24, 1)))
        {
            CstsException rejected = failure(ff.bind());
            assertEquals("BIND", rejected.operation());
            assertEquals(BindDiagnostic.NO_SUCH_SERVICE_INSTANCE, rejected.detail(BindDiagnostic.class).orElseThrow());
            assertEquals(InstanceState.UNBOUND, ff.state());
        }
    }

    /** The header in the START return, the segments, and the tracking data types through a query. */
    @Test
    public void trackingData() throws Exception
    {
        for (int version : new int[] { 1, 2 })
        {
            int number = 30 + version;
            Provider provider = new Provider();
            BufferedTrackingDataMessageDeliveryProvider delivery = trackingDataProvider(provider, number);
            BlockingQueue<TrackingDataUser.Segment> segments = new LinkedBlockingQueue<>();
            try (TrackingDataUser td = this.user.trackingData(instance(number, version)))
            {
                td.onSegment(segments::add);
                await(td.bind());
                assertEquals(EnumSet.of(TrackingDataType.RANGE, TrackingDataType.DOPPLER_INTEGRATED),
                             await(td.trackingDataTypes()));
                Instant from = Instant.parse("2007-03-16T00:00:00Z");
                assertEquals(HEADER, await(td.start(from, from.plus(Duration.ofDays(1)))));

                Instant measured = Instant.parse("2007-03-16T11:50:43Z");
                delivery.transferAtomicSegment(SEGMENT, esa.egos.csts.api.types.Time.of(measured));
                TrackingDataUser.Segment segment = segments.poll(WAIT_SECONDS, TimeUnit.SECONDS);
                assertNotNull("version " + version + ": no segment", segment);
                assertEquals(SEGMENT, segment.text());
                assertEquals(measured, segment.generationTime());

                await(td.stop());
                await(td.unbind());
            }
        }
    }

    /**
     * Queries, cyclic reports and notifications of the Monitored Data service, against the provider
     * of the MD simulator, on both issues of the framework.
     */
    @Test
    public void monitoredData() throws Exception
    {
        for (int version : new int[] { 1, 2 })
        {
            int number = 40 + version;
            MdCstsSiProviderConfig providerConfig =
                new MdCstsSiProviderConfig(50, null, null, SPACECRAFT, FACILITY, number, "CSTS-USER", "CSTS_PT1",
                                           MonitoredDataUser.DEFAULT_PROCEDURES);
            MdCstsSiProvider provider = new MdCstsSiProvider(this.providerApi, providerConfig);
            MdCollection collection = MdCollection.createSimpleMdCollection();
            provider.setMdCollection(collection);
            BlockingQueue<MonitoredDataUser.CyclicReport> reports = new LinkedBlockingQueue<>();
            BlockingQueue<Notification> notifications = new LinkedBlockingQueue<>();
            try (MonitoredDataUser md = this.user.monitoredData(instance(number, version)))
            {
                md.onCyclicReport(reports::add);
                md.onNotification(notifications::add);
                await(md.bind());

                List<QualifiedParameter> queried = await(md.query(collection.getParameterNameSet()));
                assertEquals("version " + version, 2, queried.size());

                await(md.startCyclicReport(Duration.ofMillis(100), collection.getParameterNameSet()));
                MonitoredDataUser.CyclicReport first = reports.poll(WAIT_SECONDS, TimeUnit.SECONDS);
                MonitoredDataUser.CyclicReport second = reports.poll(WAIT_SECONDS, TimeUnit.SECONDS);
                assertNotNull("version " + version + ": no cyclic report", second);
                assertEquals(2, first.parameters().size());
                assertEquals(first.sequenceCounter() + 1, second.sequenceCounter());
                await(md.stopCyclicReport());

                // a cycle below the minimum the provider allows
                CstsException tooShort = failure(md.startCyclicReport(Duration.ofMillis(10),
                                                                      collection.getParameterNameSet()));
                assertEquals("START", tooShort.operation());
                assertTrue(tooShort.detail().isPresent());

                await(md.startNotification(collection.getEventNames()));
                collection.fireAllEvents();
                Notification notification = awaitNotification(notifications);
                assertEquals(collection.getEventNames().getParameterNames().get(0).getOid(), notification.event());
                await(md.stopNotification());

                await(md.unbind());
            }
            finally
            {
                provider.destroy();
            }
        }
    }

    // ---------------------------------------------------------------- the provider side

    private SequenceControlledFrameDataProcessingProvider forwardFrameProvider(Provider provider, int number)
        throws Exception
    {
        IServiceInstance si = this.providerApi.createServiceInstance(identifier(OIDs.forwardFrame, number), 1, provider);
        provider.si = si;
        this.providerInstances.add(si);
        SequenceControlledFrameDataProcessingProvider frames =
            si.createProcedure(SequenceControlledFrameDataProcessingProvider.class, ProcedureRole.PRIME, 0);
        frames.getInputQueueSize().initializeValue(3);
        frames.setAuthorizedGvcid(SequenceControlledFrameDataProcessingProvider.TC_MASK, GVCID);
        frames.setFrameLengths(8, 64);
        InformationQueryProvider query = si.createProcedure(InformationQueryProvider.class, ProcedureRole.SECONDARY, 0);
        query.getLabelLists().initializeValue(Collections.singletonList(
            Label.of(OIDs.pSCFDPauthorizedGvcid, ProcedureType.of(OIDs.sequenceControlledFrameDataProcessing))));
        provider.mte = si.createProcedure(MasterThrowEventProvider.class, ProcedureRole.SECONDARY, 0);
        provider.mte.setMasterThrowEventEnabled(true);
        si.setPeerIdentifier("CSTS-USER");
        si.setResponderPortIdentifier("CSTS_PT1");
        si.configure();
        return frames;
    }

    private BufferedTrackingDataMessageDeliveryProvider trackingDataProvider(Provider provider, int number)
        throws Exception
    {
        IServiceInstance si = this.providerApi.createServiceInstance(identifier(OIDs.trackingDataService, number), 2,
                                                                     provider);
        provider.si = si;
        this.providerInstances.add(si);
        BufferedTrackingDataMessageDeliveryProvider delivery =
            si.createProcedure(BufferedTrackingDataMessageDeliveryProvider.class, ProcedureRole.PRIME, 0);
        delivery.getReturnBufferSize().initializeValue(1);
        delivery.getDeliveryLatencyLimit().initializeValue(1);
        delivery.setTrackingDataTypes(EnumSet.of(TrackingDataType.RANGE, TrackingDataType.DOPPLER_INTEGRATED));
        delivery.setTdmHeader(HEADER);
        InformationQueryProvider query = si.createProcedure(InformationQueryProvider.class, ProcedureRole.SECONDARY, 0);
        query.getLabelLists().initializeValue(Collections.singletonList(
            Label.of(OIDs.pBTDMDtrackingDataTypes, ProcedureType.of(OIDs.buffTrkDataMsgDel))));
        si.setPeerIdentifier("CSTS-USER");
        si.setResponderPortIdentifier("CSTS_PT1");
        si.configure();
        return delivery;
    }

    private static ServiceInstanceIdentifier identifier(ObjectIdentifier service, int number)
    {
        return new ServiceInstanceIdentifier(SPACECRAFT, FACILITY, service, number);
    }

    private static byte[] frame(byte[] gvcid, int length)
    {
        byte[] frame = new byte[length];
        System.arraycopy(gvcid, 0, frame, 0, Math.min(4, length));
        frame[0] |= 0x20;
        frame[2] |= (byte) (((length - 1) >> 8) & 0x03);
        frame[3] = (byte) (length - 1);
        return frame;
    }

    /** The provider application: performs the directives it gets, on a thread of its own. */
    private final class Provider implements IServiceInform
    {
        volatile IServiceInstance si;

        volatile MasterThrowEventProvider mte;

        /** Acknowledge directives, but do not complete them. */
        volatile boolean holdDirectives;

        final BlockingQueue<IExecuteDirective> directives = new LinkedBlockingQueue<>();

        @Override
        public void informOpInvocation(IOperation operation)
        {
            if (operation.getType() == OperationType.EXECUTE_DIRECTIVE)
            {
                IExecuteDirective directive = (IExecuteDirective) operation;
                CstsClientTest.this.providerApplication.execute(() -> {
                    this.mte.acknowledgeDirective(directive);
                    if (!this.holdDirectives)
                    {
                        this.mte.actionCompletedSuccesfully(directive);
                    }
                    this.directives.add(directive);
                });
            }
        }

        @Override
        public void informOpAcknowledgement(IAcknowledgedOperation operation)
        {
            // a provider gets none
        }

        @Override
        public void informOpReturn(IConfirmedOperation operation)
        {
            // a provider gets none
        }

        @Override
        public void protocolAbort()
        {
            // the tests see it on the user side
        }
    }

    // ---------------------------------------------------------------- waiting

    private static <T> T await(CompletableFuture<T> future) throws Exception
    {
        try
        {
            return future.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }
        catch (ExecutionException e)
        {
            throw new AssertionError("failed: " + e.getCause(), e.getCause());
        }
        catch (TimeoutException e)
        {
            throw new AssertionError("no result within " + WAIT_SECONDS + " s", e);
        }
    }

    private static CstsException failure(CompletableFuture<?> future) throws Exception
    {
        try
        {
            Object result = future.get(WAIT_SECONDS, TimeUnit.SECONDS);
            throw new AssertionError("completed with " + result);
        }
        catch (ExecutionException e)
        {
            assertSame(CstsException.class, e.getCause().getClass());
            return (CstsException) e.getCause();
        }
    }

    private static Notification awaitNotification(BlockingQueue<Notification> notifications) throws InterruptedException
    {
        Notification notification = notifications.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertNotNull("no notification", notification);
        return notification;
    }
}
