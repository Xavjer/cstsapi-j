package esa.egos.csts.api.serviceinstance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;

import esa.egos.csts.api.CstsTestWatcher;
import esa.egos.csts.api.TestBootstrap;
import esa.egos.csts.api.diagnostics.PeerAbortDiagnostics;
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
import esa.egos.csts.api.operations.IOperation;
import esa.egos.csts.api.operations.IProcessData;
import esa.egos.csts.api.serviceinstance.impl.ServiceInstanceIdentifier;
import esa.egos.csts.api.types.SfwVersion;
import esa.egos.csts.forward.frame.procedures.SequenceControlledFrameDataProcessingProvider;
import esa.egos.csts.forward.frame.procedures.SequenceControlledFrameDataProcessingUser;
import esa.egos.proxy.spl.Association;

/**
 * What the receiving thread delivers upwards no longer needs the monitor of the service instance
 * (C26), which a sending thread holds while it waits for the lock of the association. For a
 * PEER-ABORT the receiving thread keeps that lock while it tells the service instance, which reset
 * its counters under the monitor: a thread sending at that moment and the receiving thread waited
 * for each other for good. Returns and invocations waited for the end of a send.
 * <p>
 * The tests hold the monitor, as a sending thread does, and expect the deliveries anyway.
 */
public class DeliveryWhileSendingTest
{
    @Rule
    public TestRule testWatcher = new CstsTestWatcher();

    private static final ObjectIdentifier SPACECRAFT = ObjectIdentifier.of(1, 3, 112, 4, 7, 0);

    private static final ObjectIdentifier FACILITY = ObjectIdentifier.of(1, 3, 112, 4, 6, 0);

    private static final byte[] GVCID = { 0x01, 0x23, 0x14, 0x00 };

    private ICstsApi providerApi;

    private ICstsApi userApi;

    private IServiceInstance providerSi;

    private IServiceInstance userSi;

    private SequenceControlledFrameDataProcessingProvider scfdpProvider;

    @BeforeClass
    public static void setUpClass() throws Exception
    {
        TestBootstrap.initCs();
    }

    @Before
    public void setUp() throws Exception
    {
        this.providerApi = new CstsProviderApi("Delivery Test Provider API");
        this.providerApi.initialize(new File("src/test/resources/ProviderConfig1.xml").getAbsolutePath());
        this.providerApi.start();
        this.userApi = new CstsUserApi("Delivery Test User API");
        this.userApi.initialize(new File("src/test/resources/UserConfig1.xml").getAbsolutePath());
        this.userApi.start();
    }

    @After
    public void tearDown() throws Exception
    {
        if (this.userSi != null)
        {
            this.userApi.destroyServiceInstance(this.userSi);
        }
        if (this.providerSi != null)
        {
            this.providerApi.destroyServiceInstance(this.providerSi);
        }
        this.providerApi.stop();
        this.userApi.stop();
    }

    @Test
    public void peerAbortWhileTheApplicationSends() throws Exception
    {
        Peer user = new Peer();
        SequenceControlledFrameDataProcessingUser scfdpUser = instances(9, user);
        assertEquals(CstsResult.SUCCESS, this.userSi.getAssociationControlProcedure().bind());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.BIND).getResult());
        assertEquals(CstsResult.SUCCESS, scfdpUser.requestDataProcessing(10));
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.START).getResult());

        ReentrantLock association = innerLock(this.userSi);
        synchronized (this.userSi)
        {
            this.providerSi.getAssociationControlProcedure().abort(PeerAbortDiagnostics.OTHER_REASON);
            long end = System.currentTimeMillis() + 5_000;
            while (!association.isLocked() && !user.peerAborted && System.currentTimeMillis() < end)
            {
                Thread.sleep(1);
            }
            // a sending thread takes the association next: the receiving thread lets go of it
            boolean taken = association.tryLock(5, TimeUnit.SECONDS);
            if (taken)
            {
                association.unlock();
            }
            assertTrue("the receiving thread keeps the association", taken);
        }
        long end = System.currentTimeMillis() + 5_000;
        while (!user.peerAborted && System.currentTimeMillis() < end)
        {
            Thread.sleep(5);
        }
        assertTrue("the PEER-ABORT reached the application", user.peerAborted);
    }

    @Test
    public void deliveriesWhileTheApplicationSends() throws Exception
    {
        Peer user = new Peer();
        SequenceControlledFrameDataProcessingUser scfdpUser = instances(8, user);
        SequenceControlledFrameDataProcessingProvider scfdp = this.scfdpProvider;

        assertEquals(CstsResult.SUCCESS, this.userSi.getAssociationControlProcedure().bind());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.BIND).getResult());
        assertEquals(CstsResult.SUCCESS, scfdpUser.requestDataProcessing(10));
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.START).getResult());

        synchronized (this.userSi)
        {
            // a return while a thread of the application holds the service instance
            assertEquals(CstsResult.SUCCESS, scfdpUser.processData(10, frame(), true));
            assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.CONFIRMED_PROCESS_DATA).getResult());

            // and an invocation
            IProcessData data = scfdp.fetchAndProcess();
            scfdp.completeProcessing(data);
            assertEquals(OperationType.NOTIFY, user.awaitInvocation().getType());
        }

        assertEquals(CstsResult.SUCCESS, scfdpUser.endDataProcessing());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.STOP).getResult());
        assertEquals(CstsResult.SUCCESS, this.userSi.getAssociationControlProcedure().unbind());
        assertEquals(OperationResult.POSITIVE, user.awaitReturn(OperationType.UNBIND).getResult());
    }

    /** The provider and the user service instance, each with a Sequence-Controlled Frame Data Processing. */
    private SequenceControlledFrameDataProcessingUser instances(int number, Peer user) throws Exception
    {
        this.providerSi = this.providerApi.createServiceInstance(identifier(number), 1, new Peer());
        this.scfdpProvider =
            this.providerSi.createProcedure(SequenceControlledFrameDataProcessingProvider.class, ProcedureRole.PRIME, 0);
        this.scfdpProvider.getInputQueueSize().initializeValue(3);
        this.scfdpProvider.setAuthorizedGvcid(SequenceControlledFrameDataProcessingProvider.TC_MASK, GVCID);
        this.scfdpProvider.setFrameLengths(8, 64);
        this.providerSi.setPeerIdentifier("CSTS-USER");
        this.providerSi.setResponderPortIdentifier("CSTS_PT1");
        this.providerSi.configure();

        this.userSi = this.userApi.createServiceInstance(identifier(number), 1, user);
        this.userSi.setSfwVersion(SfwVersion.B2);
        SequenceControlledFrameDataProcessingUser scfdpUser =
            this.userSi.createProcedure(SequenceControlledFrameDataProcessingUser.class, ProcedureRole.PRIME, 0);
        this.userSi.setPeerIdentifier("CSTS-PROVIDER");
        this.userSi.setResponderPortIdentifier("CSTS_PT1");
        this.userSi.configure();
        return scfdpUser;
    }

    private static ReentrantLock innerLock(IServiceInstance si) throws ReflectiveOperationException
    {
        Association association = (Association) ((AbstractServiceInstance) si).getProxyInitiate();
        Field field = Association.class.getDeclaredField("innerLock");
        field.setAccessible(true);
        return (ReentrantLock) field.get(association);
    }

    private static byte[] frame()
    {
        byte[] frame = new byte[16];
        System.arraycopy(GVCID, 0, frame, 0, 4);
        frame[0] |= 0x20;
        frame[3] = 15;
        return frame;
    }

    private static ServiceInstanceIdentifier identifier(int instanceNumber)
    {
        return new ServiceInstanceIdentifier(SPACECRAFT, FACILITY, OIDs.forwardFrame, instanceNumber);
    }

    /** Collects what the API delivers. */
    static final class Peer implements IServiceInform
    {
        private final BlockingQueue<IConfirmedOperation> returns = new LinkedBlockingQueue<>();

        private final BlockingQueue<IOperation> invocations = new LinkedBlockingQueue<>();

        volatile boolean peerAborted;

        @Override
        public void informOpInvocation(IOperation operation)
        {
            if (operation.getType() == OperationType.PEER_ABORT)
            {
                this.peerAborted = true;
            }
            else if (operation.getType() != OperationType.BIND && operation.getType() != OperationType.UNBIND)
            {
                this.invocations.add(operation);
            }
        }

        @Override
        public void informOpAcknowledgement(IAcknowledgedOperation operation)
        {
            // none in this test
        }

        @Override
        public void informOpReturn(IConfirmedOperation operation)
        {
            this.returns.add(operation);
        }

        @Override
        public void protocolAbort()
        {
            // none in this test
        }

        IConfirmedOperation awaitReturn(OperationType type) throws InterruptedException
        {
            IConfirmedOperation operation = this.returns.poll(5, TimeUnit.SECONDS);
            assertNotNull("no " + type + " return", operation);
            assertEquals(type, operation.getType());
            return operation;
        }

        IOperation awaitInvocation() throws InterruptedException
        {
            IOperation operation = this.invocations.poll(5, TimeUnit.SECONDS);
            assertNotNull("no invocation", operation);
            return operation;
        }
    }
}
