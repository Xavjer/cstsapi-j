package esa.csts.client;

import java.util.Optional;

/**
 * An operation failed: the provider rejected it, this side refused to send it, or the association
 * ended before the return.
 * <p>
 * {@link #detail()} is the most specific diagnostic the API decoded, in the API's own type, for
 * example {@code BindDiagnostic}, {@code CyclicReportStartDiagnostics},
 * {@code ListOfParametersDiagnostics}, {@code SeqControlledDataProcDiagnostics},
 * {@code FrameDiagnostic}, {@code ExecDirAcknowledgementDiagnostic} or the common
 * {@code Diagnostic}:
 *
 * <pre>{@code
 * } catch (CompletionException e) {
 *     if (e.getCause() instanceof CstsException failed
 *         && failed.detail(FrameDiagnostic.class).orElse(null) == FrameDiagnostic.INVALID_GVCID) {
 *         ...
 *     }
 * }
 * }</pre>
 */
public final class CstsException extends RuntimeException
{
    private static final long serialVersionUID = 1L;

    private final String operation;

    private final String diagnostic;

    /** Not serialized: the diagnostics of the API are not serializable. */
    private final transient Object detail;

    CstsException(String operation, String diagnostic, Object detail)
    {
        super(operation + ": " + diagnostic);
        this.operation = operation;
        this.diagnostic = diagnostic;
        this.detail = detail;
    }

    CstsException(String operation, String diagnostic)
    {
        this(operation, diagnostic, null);
    }

    CstsException(String message, Throwable cause)
    {
        super(message, cause);
        this.operation = message;
        this.diagnostic = String.valueOf(cause.getMessage());
        this.detail = null;
    }

    /** The operation, for example START or CONFIRMED_PROCESS_DATA. */
    public String operation()
    {
        return this.operation;
    }

    /** The diagnostic as text. */
    public String diagnostic()
    {
        return this.diagnostic;
    }

    /** The diagnostic the provider returned; empty if the operation did not get that far. */
    public Optional<Object> detail()
    {
        return Optional.ofNullable(this.detail);
    }

    /** The diagnostic if it is of this type. */
    public <T> Optional<T> detail(Class<T> type)
    {
        return type.isInstance(this.detail) ? Optional.of(type.cast(this.detail)) : Optional.empty();
    }
}
