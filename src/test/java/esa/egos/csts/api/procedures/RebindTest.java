package esa.egos.csts.api.procedures;

import static org.junit.Assert.assertEquals;

import java.io.File;
import java.util.Collections;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;

import esa.egos.csts.api.CstsTestWatcher;
import esa.egos.csts.api.TestBootstrap;
import esa.egos.csts.api.TestUtils;
import esa.egos.csts.api.diagnostics.BindDiagnostic;
import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.enumerations.ProcedureRole;
import esa.egos.csts.api.exceptions.ApiException;
import esa.egos.csts.api.main.CstsProviderApi;
import esa.egos.csts.api.main.CstsUserApi;
import esa.egos.csts.api.main.ICstsApi;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.procedures.impl.ProcedureInstanceIdentifier;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.sim.impl.MdCstsSiConfig;
import esa.egos.csts.sim.impl.prv.MdCstsSiProvider;
import esa.egos.csts.sim.impl.prv.MdCstsSiProviderConfig;
import esa.egos.csts.sim.impl.usr.MdCstsSiUser;

/**
 * A user binds again right after the end of an association (C1), and a second
 * BIND for a bound service instance is rejected with 'already bound' (C2).
 */
public class RebindTest
{
    @Rule
    public TestRule testWatcher = new CstsTestWatcher();

    private static final int SFW_B1 = 1;

    private static final int SFW_B2 = 2;

    private static final int CYCLES = 50;

    private ICstsApi providerApi;

    private ICstsApi userApi;

    private MdCstsSiProvider provider;

    @BeforeClass
    public static void setUpClass() throws ApiException
    {
        TestBootstrap.initCs();
    }

    @Before
    public void setUp() throws ApiException
    {
        this.providerApi = new CstsProviderApi("Rebind Test Provider API");
        this.providerApi.initialize(new File("src/test/resources/ProviderConfig.xml").getAbsolutePath());
        this.providerApi.start();

        this.userApi = new CstsUserApi("Rebind Test User API");
        this.userApi.initialize(new File("src/test/resources/UserConfig.xml").getAbsolutePath());
        this.userApi.start();

        this.provider = new MdCstsSiProvider(this.providerApi,
                                             new MdCstsSiProviderConfig(50,
                                                                        null,
                                                                        null,
                                                                        spacecraft(),
                                                                        facility(),
                                                                        0,
                                                                        "CSTS_USER",
                                                                        "CSTS_PT1",
                                                                        procedures()));
    }

    @After
    public void tearDown() throws ApiException
    {
        this.provider.destroy();
        this.providerApi.stop();
        this.userApi.stop();
    }

    /**
     * The provider used to free the service instance only after the TML
     * connection of the old association was torn down. A BIND sent right after
     * the UNBIND return could find it still taken.
     */
    @Test
    public void bindRightAfterUnbindReturn() throws Exception
    {
        for (int sfw : new int[] { SFW_B1, SFW_B2 })
        {
            MdCstsSiUser user = user(sfw);
            for (int cycle = 0; cycle < CYCLES; cycle++)
            {
                TestUtils.verifyResult(user.bind(), "BIND " + cycle);
                TestUtils.verifyResult(user.unbind(), "UNBIND " + cycle);
            }
            user.destroy();
        }
    }

    /**
     * Same for an association the user ends with PEER-ABORT.
     */
    @Test
    public void bindRightAfterPeerAbort() throws Exception
    {
        for (int sfw : new int[] { SFW_B1, SFW_B2 })
        {
            MdCstsSiUser user = user(sfw);
            for (int cycle = 0; cycle < CYCLES; cycle++)
            {
                TestUtils.verifyResult(user.bind(), "BIND " + cycle);
                TestUtils.verifyResult(user.peerAbort(), "PEER-ABORT " + cycle);
            }
            user.destroy();
        }
    }

    /**
     * A second BIND for a bound service instance gets a negative return with
     * the diagnostic 'already bound' from the communication server (C2, C3).
     * The communication server used to reset the connection as for a failed
     * authentication, could not encode the return and the BIND diagnostic
     * could neither be encoded nor decoded. The second user has the identities
     * of the communication server's configuration (initiator CSTS-USER,
     * responder CSTS-PROVIDER), the communication server answers in its own
     * name.
     */
    @Test
    public void secondBindIsRejectedAsAlreadyBound() throws Exception
    {
        ICstsApi secondUserApi = new CstsUserApi("Rebind Test Second User API");
        secondUserApi.initialize(new File("src/test/resources/UserConfig1.xml").getAbsolutePath());
        secondUserApi.start();
        try
        {
            for (int sfw : new int[] { SFW_B1, SFW_B2 })
            {
                MdCstsSiUser first = user(sfw);
                MdCstsSiUser second = new MdCstsSiUser(secondUserApi,
                                                       new MdCstsSiConfig(spacecraft(),
                                                                          facility(),
                                                                          0,
                                                                          "CSTS-PROVIDER",
                                                                          "CSTS_PT1",
                                                                          procedures()),
                                                       sfw);

                TestUtils.verifyResult(first.bind(), "BIND");
                assertEquals("second BIND, framework " + sfw, CstsResult.FAILURE, second.bind());
                assertEquals("diagnostic of the second BIND, framework " + sfw,
                             BindDiagnostic.ALREADY_BOUND.name(),
                             second.getDiagnostic());

                // the first association goes on
                TestUtils.verifyResult(first.unbind(), "UNBIND");
                TestUtils.verifyResult(first.bind(), "BIND again");
                TestUtils.verifyResult(first.unbind(), "UNBIND again");

                first.destroy();
                second.destroy();
            }
        }
        finally
        {
            secondUserApi.stop();
        }
    }

    private MdCstsSiUser user(int sfwVersion) throws ApiException
    {
        return new MdCstsSiUser(this.userApi, userConfig(), sfwVersion);
    }

    private static MdCstsSiConfig userConfig()
    {
        return new MdCstsSiConfig(spacecraft(), facility(), 0, "CSTS_PROVIDER", "CSTS_PT1", procedures());
    }

    private static ObjectIdentifier spacecraft()
    {
        return ObjectIdentifier.of(1, 3, 112, 4, 7, 0);
    }

    private static ObjectIdentifier facility()
    {
        return ObjectIdentifier.of(1, 3, 112, 4, 6, 0);
    }

    private static List<ProcedureInstanceIdentifier> procedures()
    {
        return Collections.singletonList(ProcedureInstanceIdentifier.of(ProcedureType.of(OIDs.ocoCyclicReport),
                                                                        ProcedureRole.PRIME,
                                                                        0));
    }
}
