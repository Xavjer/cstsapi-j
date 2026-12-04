package esa.egos.proxy.spl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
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
import esa.egos.csts.api.serviceinstance.IServiceInform;
import esa.egos.csts.api.serviceinstance.IServiceInstance;
import esa.egos.csts.api.serviceinstance.impl.ServiceInstanceIdentifier;
import esa.egos.csts.api.states.service.ServiceStatus;
import esa.egos.csts.api.types.SfwVersion;
import esa.egos.csts.forward.frame.procedures.SequenceControlledFrameDataProcessingProvider;
import esa.egos.csts.forward.frame.procedures.SequenceControlledFrameDataProcessingUser;

/**
 * An application aborts its association at the moment the receiving thread of the association
 * delivers the end of the connection. The aborting thread holds the association's lock and waits
 * for the receiving thread to finish, which waits for that lock: the abort hung for good (C23).
 * <p>
 * The test makes the race certain: a thread takes the lock the application's abort takes, the
 * provider aborts, and once the receiving thread waits for the lock, the same thread aborts.
 */
public class AbortWhileConnectionClosesTest
{
    @Rule
    public TestRule testWatcher = new CstsTestWatcher();

    private static final ObjectIdentifier SPACECRAFT = ObjectIdentifier.of(1, 3, 112, 4, 7, 0);

    private static final ObjectIdentifier FACILITY = ObjectIdentifier.of(1, 3, 112, 4, 6, 0);

    private ICstsApi providerApi;

    private ICstsApi userApi;

    private IServiceInstance providerSi;

    private IServiceInstance userSi;

    @BeforeClass
    public static void setUpClass() throws Exception
    {
        TestBootstrap.initCs();
    }

    @Before
    public void setUp() throws Exception
    {
        this.providerApi = new CstsProviderApi("Abort Race Test Provider API");
        this.providerApi.initialize(new File("src/test/resources/ProviderConfig1.xml").getAbsolutePath());
        this.providerApi.start();
        this.userApi = new CstsUserApi("Abort Race Test User API");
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
    public void abortWhileTheProviderAborts() throws Exception
    {
        Peer provider = new Peer();
        this.providerSi = this.providerApi.createServiceInstance(identifier(7), 1, provider);
        SequenceControlledFrameDataProcessingProvider scfdp =
            this.providerSi.createProcedure(SequenceControlledFrameDataProcessingProvider.class);
        scfdp.setRole(ProcedureRole.PRIME, 0);
        this.providerSi.addProcedure(scfdp);
        scfdp.getInputQueueSize().initializeValue(3);
        scfdp.setAuthorizedGvcid(SequenceControlledFrameDataProcessingProvider.TC_MASK, new byte[] { 0x01, 0x23, 0x14, 0 });
        scfdp.setFrameLengths(8, 64);
        this.providerSi.setPeerIdentifier("CSTS-USER");
        this.providerSi.setResponderPortIdentifier("CSTS_PT1");
        this.providerSi.configure();

        Peer user = new Peer();
        this.userSi = this.userApi.createServiceInstance(identifier(7), 1, user);
        this.userSi.setSfwVersion(SfwVersion.B2);
        SequenceControlledFrameDataProcessingUser scfdpUser =
            this.userSi.createProcedure(SequenceControlledFrameDataProcessingUser.class);
        scfdpUser.setRole(ProcedureRole.PRIME, 0);
        this.userSi.addProcedure(scfdpUser);
        this.userSi.setPeerIdentifier("CSTS-PROVIDER");
        this.userSi.setResponderPortIdentifier("CSTS_PT1");
        this.userSi.configure();

        assertEquals(CstsResult.SUCCESS, this.userSi.getAssociationControlProcedure().bind());
        IConfirmedOperation bind = user.returns.poll(20, TimeUnit.SECONDS);
        assertNotNull("BIND return", bind);
        assertEquals(OperationResult.POSITIVE, bind.getResult());

        Association association = (Association) ((esa.egos.csts.api.serviceinstance.AbstractServiceInstance) this.userSi).getProxyInitiate();
        ReentrantLock lock = innerLock(association);

        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch abort = new CountDownLatch(1);
        CountDownLatch aborted = new CountDownLatch(1);
        Thread application = new Thread(() -> {
            lock.lock();
            try
            {
                locked.countDown();
                abort.await();
                this.userSi.getAssociationControlProcedure().abort(PeerAbortDiagnostics.OTHER_REASON);
                aborted.countDown();
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
            finally
            {
                lock.unlock();
            }
        }, "application aborting");
        application.setDaemon(true);
        application.start();
        assertTrue(locked.await(10, TimeUnit.SECONDS));

        // the provider ends the association; the user's receiving thread delivers it and waits
        this.providerSi.getAssociationControlProcedure().abort(PeerAbortDiagnostics.OTHER_REASON);
        long end = System.currentTimeMillis() + 10_000;
        while (!lock.hasQueuedThreads() && System.currentTimeMillis() < end)
        {
            Thread.sleep(5);
        }
        assertTrue("the receiving thread waits for the association", lock.hasQueuedThreads());

        abort.countDown();
        assertTrue("the abort returns", aborted.await(10, TimeUnit.SECONDS));
        application.join(10_000);

        end = System.currentTimeMillis() + 10_000;
        while (this.userSi.getStatus() != ServiceStatus.UNBOUND && System.currentTimeMillis() < end)
        {
            Thread.sleep(5);
        }
        assertEquals(ServiceStatus.UNBOUND, this.userSi.getStatus());

        // the association can be used again
        assertEquals(CstsResult.SUCCESS, this.userSi.getAssociationControlProcedure().bind());
        IConfirmedOperation again = user.returns.poll(20, TimeUnit.SECONDS);
        assertNotNull("BIND return after the abort", again);
        assertEquals(OperationResult.POSITIVE, again.getResult());
        assertEquals(CstsResult.SUCCESS, this.userSi.getAssociationControlProcedure().unbind());
        assertNotNull("UNBIND return", user.returns.poll(20, TimeUnit.SECONDS));
    }

    private static ReentrantLock innerLock(Association association) throws ReflectiveOperationException
    {
        Field field = Association.class.getDeclaredField("innerLock");
        field.setAccessible(true);
        return (ReentrantLock) field.get(association);
    }

    private static ServiceInstanceIdentifier identifier(int instanceNumber)
    {
        return new ServiceInstanceIdentifier(SPACECRAFT, FACILITY, OIDs.forwardFrame, instanceNumber);
    }

    /** Collects the returns, ignores the rest */
    static final class Peer implements IServiceInform
    {
        final BlockingQueue<IConfirmedOperation> returns = new LinkedBlockingQueue<>();

        @Override
        public void informOpInvocation(IOperation operation)
        {
            // BIND at the provider, PEER-ABORT at either side
            if (operation.getType() == OperationType.PEER_ABORT)
            {
                return;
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
            // the end of the connection, when it arrives first
        }
    }
}
