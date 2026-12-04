package esa.csts.client;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import esa.egos.csts.api.exceptions.ApiException;
import esa.egos.csts.api.main.CstsUserApi;
import esa.egos.csts.api.procedures.impl.ProcedureInstanceIdentifier;

/**
 * The user side of the CSTS API: one per application, created from a {@link CstsConfig}; it
 * creates the service instances and releases them all when closed.
 *
 * <pre>{@code
 * try (CstsUser csts = CstsUser.start(config);
 *      ForwardFrameUser ff = csts.forwardFrame(instance)) {
 *     ff.bind().join();
 *     ff.start(0).join();
 *     long id = ff.send(frame).join();
 *     ...
 * }
 * }</pre>
 */
public final class CstsUser implements AutoCloseable
{
    private static final Logger LOG = System.getLogger("esa.csts.client");

    private final CstsConfig config;

    private final CstsUserApi api;

    private final List<CstsServiceUser> instances = new CopyOnWriteArrayList<>();

    private final AtomicBoolean closed = new AtomicBoolean();

    private CstsUser(CstsConfig config, CstsUserApi api)
    {
        this.config = config;
        this.api = api;
    }

    /**
     * Initialises and starts the API with this configuration. The API reads its configuration from a
     * file: it is written to a temporary directory and removed once the API has read it.
     *
     * @throws CstsException if the API refuses the configuration
     */
    public static CstsUser start(CstsConfig config)
    {
        Objects.requireNonNull(config, "config");
        CstsUserApi api = new CstsUserApi("CSTS user " + config.localId());
        Path directory = null;
        Path file = null;
        try
        {
            directory = Files.createTempDirectory("csts-user");
            file = directory.resolve("UserConfig.xml");
            Files.writeString(file, config.toXml(), StandardCharsets.UTF_8);
            api.initialize(file.toString());
            api.start();
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("configuration file of the API", e);
        }
        catch (ApiException | RuntimeException e)
        {
            api.stop();
            throw new CstsException("start of the API", e);
        }
        finally
        {
            delete(file);
            delete(directory);
        }
        return new CstsUser(config, api);
    }

    private static void delete(Path path)
    {
        if (path != null)
        {
            try
            {
                Files.deleteIfExists(path);
            }
            catch (IOException e)
            {
                LOG.log(Level.WARNING, "cannot delete " + path, e);
            }
        }
    }

    public CstsConfig config()
    {
        return this.config;
    }

    /** A Monitored Data service instance with the {@link MonitoredDataUser#DEFAULT_PROCEDURES}. */
    public MonitoredDataUser monitoredData(InstanceConfig instance)
    {
        return monitoredData(instance, MonitoredDataUser.DEFAULT_PROCEDURES);
    }

    /**
     * A Monitored Data service instance with these procedures: cyclic report (also with the on-change
     * option), information query and notification, as the provider defines them.
     */
    public MonitoredDataUser monitoredData(InstanceConfig instance, List<ProcedureInstanceIdentifier> procedures)
    {
        return new MonitoredDataUser(this, instance, List.copyOf(procedures));
    }

    public TrackingDataUser trackingData(InstanceConfig instance)
    {
        return new TrackingDataUser(this, instance);
    }

    public ForwardFrameUser forwardFrame(InstanceConfig instance)
    {
        return new ForwardFrameUser(this, instance);
    }

    /** The API, for what this class does not cover. */
    public CstsUserApi unwrap()
    {
        return this.api;
    }

    /** Aborts and releases every service instance, then stops the API; once. */
    @Override
    public void close()
    {
        if (this.closed.compareAndSet(false, true))
        {
            for (CstsServiceUser instance : this.instances)
            {
                instance.close();
            }
            this.api.stop();
        }
    }

    // ---------------------------------------------------------------- for the service instances

    CstsUserApi api()
    {
        return this.api;
    }

    void register(CstsServiceUser instance)
    {
        this.instances.add(instance);
    }

    void unregister(CstsServiceUser instance)
    {
        this.instances.remove(instance);
    }
}
