package esa.egos.csts.tracking.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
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

import esa.egos.csts.api.CstsTestWatcher;
import esa.egos.csts.api.TestBootstrap;
import esa.egos.csts.api.diagnostics.StartDiagnosticType;
import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.enumerations.OperationResult;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.enumerations.ProcedureRole;
import esa.egos.csts.api.main.CstsProviderApi;
import esa.egos.csts.api.main.CstsUserApi;
import esa.egos.csts.api.main.ICstsApi;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.operations.IAcknowledgedOperation;
import esa.egos.csts.api.operations.IConfirmedOperation;
import esa.egos.csts.api.operations.IGet;
import esa.egos.csts.api.operations.IOperation;
import esa.egos.csts.api.operations.IReturnBuffer;
import esa.egos.csts.api.operations.IStart;
import esa.egos.csts.api.operations.ITransferData;
import esa.egos.csts.api.parameters.impl.ListOfParameters;
import esa.egos.csts.api.parameters.impl.QualifiedParameter;
import esa.egos.csts.api.procedures.impl.ProcedureInstanceIdentifier;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.procedures.informationquery.InformationQueryProvider;
import esa.egos.csts.api.procedures.informationquery.InformationQueryUser;
import esa.egos.csts.api.serviceinstance.IServiceInform;
import esa.egos.csts.api.serviceinstance.IServiceInstance;
import esa.egos.csts.api.serviceinstance.impl.ServiceInstanceIdentifier;
import esa.egos.csts.api.states.service.ServiceStatus;
import esa.egos.csts.api.types.Label;
import esa.egos.csts.api.types.SfwVersion;
import esa.egos.csts.api.types.Time;
import esa.egos.csts.tracking.data.procedures.BufferedTrackingDataMessageDeliveryProvider;
import esa.egos.csts.tracking.data.procedures.BufferedTrackingDataMessageDeliveryUser;
import esa.egos.csts.tracking.data.procedures.TrackingDataType;

/**
 * Tracking Data service (CCSDS 922.2-B-2) between a user and a provider of this
 * API: the TDM header in the positive START return, the atomic segments as
 * TRANSFER-DATA with the time tag of their measurement, and the configured
 * tracking data types through the Information Query procedure.
 */
public class TrackingDataTest
{
    @Rule
    public TestRule testWatcher = new CstsTestWatcher();

    private static final long WAIT_SECONDS = 20;

    private static final ObjectIdentifier SPACECRAFT = ObjectIdentifier.of(1, 3, 112, 4, 7, 0);

    private static final ObjectIdentifier FACILITY = ObjectIdentifier.of(1, 3, 112, 4, 6, 0);

    /** Figure B-1 of 922.2-B-2 */
    private static final String HEADER = "CCSDS_TDM_VERS = 1.0\n"
                                         + "CREATION_DATE = 2007-075T11:42:28.000\n"
                                         + "ORIGINATOR = JPL\n";

    /** The first segment of figure B-2 */
    private static final String SEGMENT = "META_START\n"
                                          + "TIME_SYSTEM = UTC\n"
                                          + "START_TIME = 2007-075T11:50:43.000\n"
                                          + "STOP_TIME = 2007-075T11:50:43.000\n"
                                          + "PARTICIPANT_1 = DSS-26\n"
                                          + "MODE = SEQUENTIAL\n"
                                          + "TRANSMIT_BAND = X\n"
                                          + "META_STOP\n"
                                          + "DATA_START\n"
                                          + "TRANSMIT_FREQ_1 = 2007-075T11:50:43.000 7175510611.700343\n"
                                          + "DATA_STOP\n";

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
        this.providerApi = new CstsProviderApi("Tracking Data Test Provider API");
        this.providerApi.initialize(new File("src/test/resources/ProviderConfig1.xml").getAbsolutePath());
        this.providerApi.start();
        this.userApi = new CstsUserApi("Tracking Data Test User API");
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

    @Test
    public void headerInStartReturnAndSegmentsWithTheirTime() throws Exception
    {
        for (SfwVersion sfw : new SfwVersion[] { SfwVersion.B1, SfwVersion.B2 })
        {
            Peer provider = new Peer();
            int instance = sfw == SfwVersion.B1 ? 1 : 4;
            BufferedTrackingDataMessageDeliveryProvider btdmdProvider = provider(provider, instance,
                                                                                 TrackingDataType.TRANSMIT_FREQUENCY);
            btdmdProvider.setTdmHeader(HEADER);

            Peer user = new Peer();
            BufferedTrackingDataMessageDeliveryUser btdmdUser = user(user, instance, sfw);

            bind(user);
            assertEquals(CstsResult.SUCCESS, btdmdUser.requestDataDelivery(Time.of(LocalDateTime.of(2007, 3, 16, 0, 0)),
                                                                            Time.of(LocalDateTime.of(2007, 3, 17, 0, 0))));
            IConfirmedOperation start = user.awaitReturn(OperationType.START);
            assertEquals(sfw + ": START", OperationResult.POSITIVE, start.getResult());
            assertEquals(sfw + ": TDM header", HEADER, btdmdUser.getTdmHeader());
            assertEquals(HEADER, btdmdProvider.getTdmHeader());

            Time measured = Time.of(LocalDateTime.of(2007, 3, 16, 11, 50, 43));
            assertEquals(CstsResult.SUCCESS, btdmdProvider.transferAtomicSegment(SEGMENT, measured));
            ITransferData data = (ITransferData) user.awaitInvocation(OperationType.TRANSFER_DATA);
            assertEquals(sfw + ": segment", SEGMENT, new String(data.getData(), StandardCharsets.US_ASCII));
            assertEquals(sfw + ": generation time", measured, data.getGenerationTime());

            assertEquals(CstsResult.SUCCESS, btdmdUser.endDataDelivery());
            assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.STOP).getResult());
            unbind(user);
        }
    }

    /**
     * 4.5.2.1.3.2: a positive START return carries a TDM header; without one
     * the provider cannot comply.
     */
    @Test
    public void startWithoutHeaderIsRejected() throws Exception
    {
        Peer provider = new Peer();
        provider(provider, 2, TrackingDataType.RANGE);
        Peer user = new Peer();
        BufferedTrackingDataMessageDeliveryUser btdmdUser = user(user, 2, SfwVersion.B2);

        bind(user);
        btdmdUser.requestDataDelivery(Time.of(LocalDateTime.of(2007, 3, 16, 0, 0)),
                                      Time.of(LocalDateTime.of(2007, 3, 17, 0, 0)));
        IStart start = (IStart) user.awaitReturn(OperationType.START);
        assertEquals(OperationResult.NEGATIVE, start.getResult());
        assertEquals(StartDiagnosticType.UNABLE_TO_COMPLY, start.getStartDiagnostic().getType());
        assertNull(btdmdUser.getTdmHeader());
        unbind(user);
    }

    /**
     * The tracking data types configured by service management are readable
     * through the Information Query procedure (table 4-3).
     */
    @Test
    public void trackingDataTypesThroughInformationQuery() throws Exception
    {
        for (SfwVersion sfw : new SfwVersion[] { SfwVersion.B1, SfwVersion.B2 })
        {
            int instance = sfw == SfwVersion.B1 ? 3 : 5;
            Peer provider = new Peer();
            BufferedTrackingDataMessageDeliveryProvider btdmdProvider = provider(provider, instance, TrackingDataType.RANGE,
                                                                                 TrackingDataType.DOPPLER_INTEGRATED);
            assertEquals(EnumSet.of(TrackingDataType.RANGE, TrackingDataType.DOPPLER_INTEGRATED),
                         btdmdProvider.getTrackingDataTypes());
            Peer user = new Peer();
            user(user, instance, sfw);

            bind(user);
            InformationQueryUser iq = (InformationQueryUser) user.si.getProcedure(
                ProcedureInstanceIdentifier.of(ProcedureType.of(OIDs.informationQuery), ProcedureRole.SECONDARY, 0));
            Label label = Label.of(OIDs.pBTDMDtrackingDataTypes, ProcedureType.of(OIDs.buffTrkDataMsgDel));
            assertEquals(CstsResult.SUCCESS, iq.queryInformation(ListOfParameters.of(label)));
            IGet get = (IGet) user.awaitReturn(OperationType.GET);
            assertEquals(sfw + " GET: " + get, OperationResult.POSITIVE, get.getResult());
            assertEquals(1, get.getQualifiedParameters().size());
            QualifiedParameter parameter = get.getQualifiedParameters().get(0);
            assertEquals(OIDs.pBTDMDtrackingDataTypes, parameter.getName().getOid());
            assertEquals(sfw + ": tracking data types", EnumSet.of(TrackingDataType.RANGE, TrackingDataType.DOPPLER_INTEGRATED),
                         BufferedTrackingDataMessageDeliveryUser.trackingDataTypes(parameter));
            unbind(user);
        }
    }

    private BufferedTrackingDataMessageDeliveryProvider provider(Peer peer, int instanceNumber, TrackingDataType... types)
        throws Exception
    {
        IServiceInstance si = this.providerApi.createServiceInstance(identifier(instanceNumber), 2, peer);
        peer.si = si;
        this.instances.add(si);
        BufferedTrackingDataMessageDeliveryProvider btdmd = si.createProcedure(BufferedTrackingDataMessageDeliveryProvider.class);
        btdmd.setRole(ProcedureRole.PRIME, 0);
        si.addProcedure(btdmd);
        btdmd.getReturnBufferSize().initializeValue(1);
        btdmd.getDeliveryLatencyLimit().initializeValue(1);
        btdmd.setTrackingDataTypes(EnumSet.of(types[0], types));
        InformationQueryProvider iq = si.createProcedure(InformationQueryProvider.class);
        iq.setRole(ProcedureRole.SECONDARY, 0);
        si.addProcedure(iq);
        iq.getLabelLists().initializeValue(Collections.singletonList(Label.of(OIDs.pBTDMDtrackingDataTypes,
                                                                              ProcedureType.of(OIDs.buffTrkDataMsgDel))));
        si.setPeerIdentifier("CSTS-USER");
        si.setResponderPortIdentifier("CSTS_PT1");
        si.configure();
        return btdmd;
    }

    private BufferedTrackingDataMessageDeliveryUser user(Peer peer, int instanceNumber, SfwVersion sfw) throws Exception
    {
        // the service version follows the issue: 922.2-B-1 on framework B-1, 922.2-B-2 on B-2
        IServiceInstance si = this.userApi.createServiceInstance(identifier(instanceNumber), sfw == SfwVersion.B1 ? 1 : 2, peer);
        peer.si = si;
        this.instances.add(si);
        si.setSfwVersion(sfw);
        BufferedTrackingDataMessageDeliveryUser btdmd = si.createProcedure(BufferedTrackingDataMessageDeliveryUser.class);
        btdmd.setRole(ProcedureRole.PRIME, 0);
        si.addProcedure(btdmd);
        InformationQueryUser iq = si.createProcedure(InformationQueryUser.class);
        iq.setRole(ProcedureRole.SECONDARY, 0);
        si.addProcedure(iq);
        si.setPeerIdentifier("CSTS-PROVIDER");
        si.setResponderPortIdentifier("CSTS_PT1");
        si.configure();
        return btdmd;
    }

    private static ServiceInstanceIdentifier identifier(int instanceNumber)
    {
        return new ServiceInstanceIdentifier(SPACECRAFT, FACILITY, OIDs.trackingDataService, instanceNumber);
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
    private static final class Peer implements IServiceInform
    {
        IServiceInstance si;

        private final BlockingQueue<IOperation> invocations = new LinkedBlockingQueue<>();

        private final BlockingQueue<IConfirmedOperation> returns = new LinkedBlockingQueue<>();

        private volatile boolean aborted;

        @Override
        public void informOpInvocation(IOperation operation)
        {
            if (operation.getType() == OperationType.RETURN_BUFFER)
            {
                this.invocations.addAll(((IReturnBuffer) operation).getBuffer());
            }
            else
            {
                this.invocations.add(operation);
            }
        }

        @Override
        public void informOpAcknowledgement(IAcknowledgedOperation operation)
        {
            // no acknowledged operations in this service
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

        IOperation awaitInvocation(OperationType type) throws InterruptedException
        {
            while (true)
            {
                IOperation operation = this.invocations.poll(WAIT_SECONDS, TimeUnit.SECONDS);
                assertNotNull("no " + type + " invocation", operation);
                if (operation.getType() == type)
                {
                    return operation;
                }
            }
        }
    }
}
