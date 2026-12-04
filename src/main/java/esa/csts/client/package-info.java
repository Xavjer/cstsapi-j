/**
 * A simpler user side of the CSTS API, in the manner of {@code esa.sle.client} of the SLE API:
 * the configuration in code ({@link esa.csts.client.CstsConfig}), service instances of Monitored
 * Data, Tracking Data and Forward Frame whose operations return futures, listeners for the data
 * and notifications the provider sends, and {@link esa.csts.client.CstsException} with the
 * diagnostic the provider returned.
 * <p>
 * Values (parameter lists, qualified parameters, names, directive qualifiers) are the API's own
 * types; this layer takes over the association, matching returns to invocations, threads and
 * errors. Every class gives access to the API object below it ({@code unwrap()}).
 */
package esa.csts.client;
