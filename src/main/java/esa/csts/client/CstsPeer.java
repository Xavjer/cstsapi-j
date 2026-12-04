package esa.csts.client;

import java.util.Objects;

/**
 * A provider this application binds to.
 *
 * @param id the identifier of the provider, as in its BIND return
 * @param password the password of the provider in hexadecimal, empty without authentication
 * @param authentication which operations carry credentials
 */
public record CstsPeer(String id, String password, Authentication authentication)
{
    /** Which operations carry credentials. */
    public enum Authentication
    {
        NONE("NONE"),
        BIND("BIND_ONLY"),
        ALL("ALL");

        private final String configValue;

        Authentication(String configValue)
        {
            this.configValue = configValue;
        }

        String configValue()
        {
            return this.configValue;
        }
    }

    public CstsPeer
    {
        CstsConfig.requireText(id, "id");
        Objects.requireNonNull(password, "password");
        Objects.requireNonNull(authentication, "authentication");
        if (!password.matches("([0-9a-fA-F]{2})*"))
        {
            throw new IllegalArgumentException("password: hexadecimal octets");
        }
        if (authentication != Authentication.NONE && password.isEmpty())
        {
            throw new IllegalArgumentException("authentication " + authentication + " needs a password");
        }
    }

    public static CstsPeer unauthenticated(String id)
    {
        return new CstsPeer(id, "", Authentication.NONE);
    }
}
