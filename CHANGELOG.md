# Changelog of the fork Xavjer/cstsapi-j

Modifications of ESA's CSTS API ([esa/cstsapi-j](https://github.com/esa/cstsapi-j)), released
under the ESA Public License (ESA-PL) Weak Copyleft (Type 2) v2.4 as the original. The release
notes of ESA's versions are in `doc/`; the git history has every change in detail.

Contributor: Xavjer (https://github.com/Xavjer)

## 2.0.13-xavjer.1

Fork of esa/cstsapi-j 2.0.13 (commit b0d3fe2), built for Java 25 as the base of the CSTS work of
[Xavjer/sleapi-j](https://github.com/Xavjer/sleapi-j) (roadmap P8.3). The API is unchanged.

- Build: Gradle 9.9.2 (wrapper) instead of Maven, Java 25 (toolchain, release 25) instead of 8.
- Dependencies pinned in `gradle/libs.versions.toml`, their checksums in
  `gradle/verification-metadata.xml`: jASN1 1.11.3, commons-lang3 3.22.0 (was 3.4), JAXB API
  2.3.3 and implementation 2.3.9 (was 2.3.3), OSGi core 8.0.0 at compile time only (was 7.0.0),
  JUnit 4.13.2 for the tests.
- The jASN1 compiler and ANTLR are no longer dependencies of the library and no longer in the jar
  (they were in `src/main/resources` and exported by the bundle as `antlr.*`). The build runs the
  compiler only to check that `src-gen` matches the ASN.1 modules (`checkGeneratedAsn1`, part of
  `check`; `updateGeneratedAsn1` regenerates).
- OSGi bundle made by bnd: symbolic name `esa.egos.csts.api` and main class as before, exports
  `esa.*`, `b1.*` and `b2.*` at version 2.0.13.
- Removed: `pom.xml`, the Maven assembly descriptors, the deployment script, the binary
  `bin/csts.api-1.0.1.jar` and the Eclipse launch files of the jASN1 compiler.
- CI on every push (build, tests, generated code, checksums). Releases are GitHub releases with
  the jar, the sources jar and the POM (workflow `release`).

Fixes (the first CI runs failed one to eight tests per run, different ones each time):

- C1, rebind race in the communication server: the association proxy freed the service
  instance's link only after the TML channel was torn down, which waits for the peer to close
  the connection and for the idle sending thread of the channel (up to 100 ms). A user binding
  again right after the UNBIND return or a PEER-ABORT could find the instance still taken and
  got 'already bound' (seen as protocol abort, see C2). The link is now free before the final
  PDU leaves; messages for the API queued before still go out first. Claiming the link is one
  step, two BINDs for the same instance can no longer both take it.
- C2, BIND rejected by the communication server (already bound, no such service instance): the
  authentication flag was never set for these, so the proxy reset the connection as for a
  failed authentication; the reason was not passed on and the proxy's translator could not
  encode a BIND return without a service instance. The user now gets a negative BIND return
  with the diagnostic, in the name of the communication server (its `local_id`).
- C3, BIND diagnostic: the extension was handed over without being encoded (a negative BIND
  return could not be encoded at all, also not by the API) and never decoded (every diagnostic
  came out as INVALID, 'service type not supported' was missing).
- Tests: `RebindTest` (C1, C2 for frameworks B1 and B2), `BindDiagnosticTest` (C3).
