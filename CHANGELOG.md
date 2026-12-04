# Changelog of the fork Xavjer/cstsapi-j

Modifications of ESA's CSTS API ([esa/cstsapi-j](https://github.com/esa/cstsapi-j)), released
under the ESA Public License (ESA-PL) Weak Copyleft (Type 2) v2.4 as the original. The release
notes of ESA's versions are in `doc/`; the git history has every change in detail.

Contributor: Xavjer (https://github.com/Xavjer)

## 2.0.13-xavjer.4

- C23, abort while the connection ends: an application that aborted or released an association at
  the moment the receiving thread delivered the end of the connection hung for good. The aborting
  thread held the association's lock while the channel waited for its receiving thread, which
  waited for that lock on its way into the association. The receiving thread now gives up once
  the association has asked its channel to end the connection (`IChannelInitiate.isClosedLocally`);
  the thread that holds the lock handles the end itself. The channel names itself in its calls to
  the association (`IChannelInform`, new default methods), so the association can tell them apart.
  The lock is taken once per call: for a received PDU the state processing lets go of it while it
  calls the service instance, which a second hold would prevent.
  `AbortWhileConnectionClosesTest` forces the race: it hung before, and the association binds
  again after it now. This was the open point of 2.0.13-xavjer.3.
- C24, matching returns to invocations: `IServiceInform.informOpInvoked` (a new default method)
  tells the application each operation it invokes, on the invoking thread, once the invoke
  identifier is assigned and before the operation goes to the proxy. An application that keeps
  several operations of a procedure outstanding (frames, directives) had no way to learn which
  invoke identifier the procedure gave its operation.
- C25, PEER-ABORT of the peer: the reading of a TML header waited for all eight octets
  (CSTSAPI-29), so the single urgent octet of a PEER-ABORT followed by the end of the connection
  became an 'unexpected close': the application saw a protocol abort without the diagnostic of
  the peer. One octet and then the end is now the PEER-ABORT again, as SLEAPIJ-33 does in the
  SLE API. `CstsClientTest.peerAbortOfTheProvider` failed before.
- C26, deliveries while the application sends: a thread that sends holds the monitor of the
  service instance while it waits for the lock of the association. The receiving thread took that
  monitor on its way up: for a return, an acknowledgement or an invocation it waited for the end
  of the send, and for a PEER-ABORT or a protocol abort, which it delivers with the association's
  lock held, both threads waited for good (the service instance reset its counters under the
  monitor). The way up no longer takes the monitor: the list of pending local returns is a
  concurrent list, the counters are atomic. `DeliveryWhileSendingTest` holds the monitor as a
  sending thread does: the receiving thread kept the association after a PEER-ABORT and the
  deliveries did not arrive before, both pass now.
- The reports of the API (alarms and information, for example on the OID configuration or a
  failed socket) went to standard output; they go to the API's logger `CSTS_LOG.CSTS_API_LOGGER`
  now, alarms as WARNING, the rest as INFO, so the application decides where they end up.
- A simpler user side, package `esa.csts.client`, in the manner of `esa.sle.client` of the SLE
  API: the configuration in code (`CstsConfig`, written to a temporary file for the API and
  removed once read), `CstsUser` for the API, `MonitoredDataUser` (cyclic reports, queries,
  notifications), `TrackingDataUser` (START with the TDM header, segments, tracking data types)
  and `ForwardFrameUser` (frames numbered by the client, reset, directives through the Master
  Throw Event procedure). Operations return futures; rejections fail with `CstsException`, whose
  `detail()` is the most specific diagnostic the API decoded (`FrameDiagnostic`,
  `SeqControlledDataProcDiagnostics`, `BindDiagnostic`, `CyclicReportStartDiagnostics` and so
  on). Values stay the API's types. `CstsClientTest` runs each service against the providers of
  the API.

## 2.0.13-xavjer.3

Forward Frame service (CCSDS 922.3-B-1, roadmap P8.5) and the defects of the framework
procedures it builds on. The service is defined on framework issue 2 only (service version 1).

- Forward Frame: package `esa.egos.csts.forward.frame.procedures`.
  - Sequence-Controlled Frame Data Processing (`SequenceControlledFrameDataProcessingProvider`
    and `...User`): the input-queue-size of the START, the checks of a frame against the GVCID
    bit mask, the authorized GVCID and the frame lengths with the negative returns 'invalid
    GVCID', 'frame too short' and 'frame too long', the counters of received, submitted and
    processed frames.
  - Buffered Frame Data Processing (`BufferedFrameDataProcessingProvider` and `...User`): the
    three parameters of the START, reported in one configuration change notification, the same
    checks with the events 'invalid GVCID', 'frame too short' and 'frame too long' carrying the
    data-unit-id (`ForwardFrameEvents`), the counters.
  - Master Throw Event (`MasterThrowEventProvider` and `...User`): directives refused with
    'master throw event disabled' while the procedure is disabled, and with 'unknown directive'
    unless they are for a functional resource instance.
  - Masks for TC, AOS and USLP frames. Where the book does not order the checks, the GVCID comes
    first; a frame of fewer than four octets is too short. 'Increment the input-queue-size'
    (4.5.3.4 b, 5.5.3.4 c) is read as the fill of the queue, which the framework keeps; the
    configured size stays as set.
- ASN.1 of 922.3-B-1 annexes B to F in `src/main/resources/asn1_b2/922.3-B-1.asn`, classes in
  `src-gen` (`b2.ccsds.buffered`, `forward`, `master`, `sequence`), OIDs in `OIDs`. New
  configuration parameter types: `OctetStringConfigurationParameter`, `ReadOnlyIntegerParameter`.
- Sequence-Controlled Data Processing:
  - C7, expiry: a data unit counted as expired while its latest start time was still ahead, and
    one that had expired was processed. Now the reverse, and an expired data unit is not handed
    to production (`fetchAndProcess` returns null).
  - C8, data unit sequence: a rejected PROCESS-DATA moved the expected data-unit-id on, so after
    one rejection every following invocation was out of sequence. The expected value now
    follows the last positive return (4.8.3.2.3) and wraps to zero after 4294967295.
  - C9, reset: in the locked state the reset waited for the next change of production to
    operational, also when production already was operational (forever, the association's
    thread blocked); the wake-ups of production could get lost between check and wait; the
    first-data-unit-id of the directive was not taken over when the reset left the locked state.
  - C10, PROCESS-DATA returns: the data-unit-id of a return is the one the provider expects
    (4.8.4.2.4), not -1 before the first accepted invocation; 'late data' when the latest start
    time has already passed (4.8.4.2.7.1 f); in the locked state 'unable to process' while
    production is halted, and the return extension the other negative returns carry; a new
    START restarts the sequence at its first-data-unit-id. The user side decoded the diagnostic
    extension also for diagnostics that have none.
  - C12: a production status change while inactive was taken as a protocol error and aborted
    the association; it is ignored (table 4-44).
  - C14, issue 2 reset directive: the qualifier is the embedded `PSCDPresetDirectiveDirQualType`
    (4.8.4.4.3.2); the issue 1 form could not be encoded. `requestReset(long)` sets the
    next data-unit-id; a reset whose qualifier cannot be read gets 'unknown qualifier'.
- C11, production status in issue 2: the value of the ENUMERATED was never set (the call meant
  to set it takes a buffer size), so every Data Processing notification of issue 2 failed.
- C13, confirmed PROCESS-DATA was always created as the issue 1 operation, which the issue 2
  codec cannot encode; created and decoded for the issue of the service instance now.
- Buffered Data Processing:
  - C16, forward buffers: every FORWARD-BUFFER PDU was added to one shared buffer, so each
    buffer queued the invocations of all earlier ones again; the size limit is the maximum
    forward buffer size (4.7.3.2.1.4), not the Input Queue size.
  - C17, transfer modes: in complete mode reading stopped and never resumed (the flag that
    allowed the resumption was never set), which blocked the association for good; it now
    resumes when a forward buffer of maximum size fits again, and production can notify
    meanwhile. In timely mode the provider discarded as many queued data units as it had
    received instead of as many as needed (4.7.3.2.2.4).
  - C18, latency timers: cancelling a data unit without a timer threw; the timers are shared by
    three threads and are kept in a concurrent map.
  - C19, notifications: an event of a derived procedure threw an exception; the configuration
    change notification lacked the Data Processing extension.
- Throw Event:
  - C20: the user side decoded the extension of a return diagnostic that had none.
  - C21, issue 2 names the functional resource of a directive by type and instance
    (`DirectiveQualifier(FunctionalResourceName, ...)`); with the instance number only the
    encoder failed.
  - C22: the issue 2 codec used the issue 1 PDU types and could encode nothing.
- C15, communication server: the registration of a responder port never received its link, so
  the closing of any link removed the registrations of all other service instances; a second
  listen on a port failed and its cleanup closed the listener in use; a lock stayed taken when
  a port had no listener. Seen as 'Failure to connect' when service instances were created in
  quick succession.
- Known and open: when an application aborts an association while the peer closes the
  connection, the aborting thread can wait forever for the receiving thread, which waits for
  the association's lock. Upstream behaviour, not changed here. Fixed in 2.0.13-xavjer.4 (C23).
- Tests: `ForwardFrameTest` (the three procedures and C7 to C22 in passing), `FrameCheckTest`.
  The test configurations know the Forward Frame service type.

## 2.0.13-xavjer.2

Tracking Data service (CCSDS 922.2-B-2, roadmap P8.4) and three defects found on the way.

- Tracking Data: package `esa.egos.csts.tracking.data.procedures`. The Buffered Tracking Data
  Message Delivery procedure (`BufferedTrackingDataMessageDeliveryProvider` and `...User`),
  derived from Buffered Data Delivery: the TDM header in the positive START return (a START
  while the provider has no header gets 'unable to comply'), each TDM atomic segment as a
  TRANSFER-DATA with the time tag of its measurement, the tracking data types as configuration
  parameter `pBTDMDtrackingDataTypes` readable through the Information Query procedure. The
  service version follows the issue: 1 on framework issue 1, 2 on issue 2.
- ASN.1 of 922.2-B-2 annexes C to E in `src/main/resources/asn1_b2/922.2-B-2.asn`, classes in
  `src-gen` (`b2.ccsds.tracking.data`), OIDs in `OIDs`. Typing errors of the book corrected and
  listed in the file.
- Buffered Data Delivery: `transferData(byte[], Time)` with a generation time of its own.
- C4, START diagnostics: the user side of Buffered Data Delivery, Cyclic Report and Notification
  decoded its procedure's diagnostic extension also for 'out of service' and 'unable to comply',
  which have none: NullPointerException in the user's thread, the application never got the
  negative return. Decoded only when extended now.
- C5, labels of framework issue 2: a label there is the Published Identifier only (921.1-B-2, E7
  and E8). Decoded labels never equalled the typed labels of parameters and events, so GET,
  cyclic reports and notifications by label found nothing in issue 2. `Label.matches` compares
  the identifier when one side is an issue 2 label.
- C6, parameter values of framework issue 2: a value there is the parameter's own type embedded
  under its Published Identifier (C2.3, F3.16); the API left it empty, the provider failed to
  encode the GET return (NullPointerException in its thread, the user waited in vain). The
  configuration parameters of the framework (F3.16) and of Tracking Data now have their issue 2
  form (`Issue2ParameterValues`); a parameter without one is reported 'undefined'.
- Tests: `TrackingDataTest` (both framework issues), `TrackingDataOidsTest`, `LabelTest`,
  `Issue2ParameterValuesTest`. The test configurations know the Tracking Data service type.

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
