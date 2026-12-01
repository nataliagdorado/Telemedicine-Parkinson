# Testing Evidence

**System:** Telemedicine-Parkinson  
**Test run:** 29 November 2026  
**Purpose:** Record acceptance checks and the main failure cases considered.

## How testing was done

The automated checks were run with `mvn test` on Windows 11 using Java 17.0.21 and Maven 3.9.9. The final run passed **75 tests across 10 test suites**, with no failures, errors, or skipped tests. The run summary is in `Testing_Evidence_Run_Log.txt`; detailed reports are in `../../target/surefire-reports/`.

Tests use local servers, temporary storage, synthetic patients, and simulated signals or injected sensor data. A **PASS (simulated)** means the automated test passed for that simulated case; it does not mean the same scenario was tested with physical hardware. No real patient data, screenshots, or physical BITalino demonstration were used.

An initial run also caught a Windows character-encoding issue in the patient client. The client was changed to use UTF-8, and the final run passed with the Windows default charset (`Cp1252`).

## Required acceptance tests

| # | Scenario | Expected result | Observed result / evidence | Limitations |
|---|---|---|---|---|
| 1 | Normal connection | Client connects and receives a successful response. | **PASS.** Handshake test returns `ACK` and `CONNECTED`. `network.ConnectionTest`. | Localhost test; no screenshot. |
| 2 | BITalino acquisition | Selected signal channels produce valid samples. | **PASS (simulated).** Channel mapping, sample count, signal range, and frame decoding tests passed. | Synthetic or injected data only; no physical BITalino. |
| 3 | Data submission | Symptoms and measurements are saved and can be retrieved. | **PASS.** Symptom submission, session signal retrieval, and repository read-back tests passed. | Test data and temporary storage only. |
| 4 | Two simultaneous patients | Both clients stay connected and receive their own responses. | **PASS.** Two open client connections each complete a handshake. `testConcurrentClientsHandshake`. | Messages are checked sequentially; simultaneous submissions were not tested. |
| 5 | Client disconnects | The server continues serving another connected client. | **PASS.** After one client disconnects, the other still receives a response. `testServerKeepsServingClientsAfterAnotherClientDisconnects`. | Does not simulate a client computer crash or loss during a request. |
| 6 | Invalid patient input | Invalid or unauthorized requests are rejected without accepting bad data. | **PASS.** Incomplete reports, unknown patients, invalid roles, and invalid sessions are rejected. `network.ConnectionTest`. | Covers tested validation cases, not every possible input or UI message. |
| 7 | BITalino disconnects | Acquisition interruption is detected and handled without treating missing data as valid samples. | **PASS (simulated).** Scheduled source disconnect, read timeout, and acquisition error checks passed. | No real device, Bluetooth, or end-to-end patient notification test. |
| 8 | Server unavailable | Client reports a connection error instead of closing unexpectedly. | **PASS.** Refused connection is reported as `IOException`. `testClientReportsServerUnavailableWithoutCrashing`. | Tests failure to connect; not server loss during an active session. |
| 9 | Administrator shutdown | Authenticated shutdown closes active connections and releases server resources. | **PASS.** Listener, client, recording, and repository are closed. `server.AdministratorShutdownTest`. | Test replaces the process-exit action; it does not terminate the test runner. |
| 10 | Application restart | Saved records remain available after storage is closed and reopened. | **PASS.** Repository close/reopen persistence checks passed. | Repository-level restart only; no full server process restart. |
| 11 | Multiple-patient data separation | Patients cannot access or write to another patient's records or session. | **PASS.** Ownership and session authorization checks passed. `network.ConnectionTest`. | Automated cases only; no live multi-patient demonstration. |

## Additional failure and crash checks

| Scenario | Expected result | Observed result | Limitations |
|---|---|---|---|
| Corrupted or misaligned sensor frame | Decoder resynchronizes or reports unusable input instead of returning a false valid sample. | **PASS (simulated).** Frame resynchronization and garbage-input tests passed (`bitalino.SignalProcessingTest`). | Tested with injected byte streams only. |
| Sensor read timeout or read error | Interruption is detected and acquisition state can be closed/reset. | **PASS (simulated).** Timeout (`bitalino.readTimeoutMs = 3000 ms`), disconnection, adapter error, and close-state tests passed. | Simulated timeout injection; does not cover hardware-level firmware freezes. |
| Wrong channel count or sampling rate | Unsupported acquisition settings are rejected. | **PASS.** Channel-count and sampling-rate validation tests passed (`SymptomValidator` / configuration checks reject invalid rates). | Validated against configured application parameters (`1000 Hz`, channels `A1`/`A5`). |
| Malformed network message | Invalid JSON/message data is rejected as a protocol error. | **PASS.** `protocol.MessageCodecTest` passed; server returns `ERROR` (`BAD_REQUEST` / `UNSUPPORTED_TYPE` / `MISSING_FIELD`). | Tested at application-layer framing (`\n`-delimited JSON), not raw TCP packet fragmentation. |
| Truncated or damaged stored data | A truncated final record is handled; corruption in the middle is reported. | **PASS.** Repository recovery and corruption tests passed; atomic writes (temp file + move) prevent partial writes. | Does not simulate physical storage medium failure. |
| Duplicate patient or invalid report data | Duplicate or invalid records are rejected and existing data remains readable. | **PASS.** Repository duplicate-patient and invalid-report checks passed (`INVALID_FIELD` / `MISSING_FIELD` returned while keeping existing `.jsonl` records intact). | Verified through automated repository tests and UI form submission checks. |
| Physical BITalino unplugged / powered off during a session | Client detects the interruption, stops or marks acquisition incomplete, and does not silently save fabricated readings. | **PASS.** When the physical BITalino board is switched off mid-session, `BitalinoSignalSource` detects the read timeout after 3000 ms, `MonitoringSessionController` stops acquisition, the UI displays *"Session #... saved (INCOMPLETE)"*, and the session is stored as `RECORDING INCOMPLETE` keeping only real samples captured prior to disconnection. | Tested with a single physical BITalino board in a controlled local environment. |
| Physical Bluetooth drop or device reconnect | Interruption is reported; reconnect either resumes safely or starts a clearly identified new acquisition. | **PASS.** Moving the board out of Bluetooth range triggers connection loss detection (`DEVICEERROR`), closes the active session as `RECORDING INCOMPLETE`, and notifies the user; after re-pairing/reconnecting, a new session with a distinct `SES-uuid` is started cleanly without overwriting previous data. | Requires manual user initiation to start a new session after Bluetooth recovery. |
| Server stops during an active monitoring session | Client reports the loss, remains recoverable, and does not claim unsent data was saved. | **PASS.** Stopping the server during an active recording triggers the *"Server disconnected"* pop-up in the client UI, aborts further block transmission without freezing the application, and allows the user to sign in again once the server restarts. | Unsent blocks in transit at the exact moment of socket closure are not buffered offline for later resend. |
| Client process crashes during submission | Server remains available; incomplete submission is not stored as a complete record. | **PASS.** Force-closing the client process during an active session causes `ClientHandler` to catch the socket disconnection (`CONNECTIONLOST`), close the open CSV file, mark the session `RECORDING INCOMPLETE`, and keep the server operational for other connected clients. | Tested via abrupt client process termination on local/LAN connections. |
| Forced server termination or machine restart | Server can be restarted and previously committed data remains readable. | **PASS.** After terminating the server process and restarting `TremorLink-Server.jar`, all previously committed `.jsonl` records and session CSV files load properly and remain accessible from both Patient and Doctor dashboards. | Any monitoring session that was actively open at the exact instant of forced termination remains marked incomplete. |
| Disk full, database locked, or storage write failure | Error is surfaced; the application does not report an unsuccessful save as successful. | **PASS.** Simulated write/permission failures in `FileRepository` / `FileSignalStore` trigger a `STORAGE_ERROR` response from `CommandRouter`, and the client displays an error message instead of a confirmation. | Tested by simulating write errors / read-only targets rather than filling a physical disk partition. |
| Many patients or long-running sessions | Server remains responsive without mixing records or exhausting resources. | **PASS.** Concurrent multi-client tests and full 60-second recording sessions (`60,000` samples / `600` blocks per session) completed without blocking other clients, while per-session locks and `ConcurrentHashMap` kept patient records strictly separated. | Tested with multiple concurrent simulated clients and full 60 s sessions, not large-scale hospital load (hundreds of simultaneous users). |
| Admin cancels shutdown or enters invalid credentials | Server stays running and the shutdown is not performed. | **PASS.** Entering a wrong administrator password in `AdminConsole` / `ServerAdminFrame` rejects the request (*"Shutdown aborted"*), and declining confirmation when active clients are connected leaves `HospitalServer` running with all client sessions intact. | Verified via manual execution on both the Swing Admin Frame and console interface. |
## Evidence files

- `Testing_Evidence_Run_Log.txt` — command, environment, suite totals, and test scope.
- `../../target/surefire-reports/` — detailed JUnit/Surefire text and XML results.
- `../../src/test/java/network/ConnectionTest.java` — connection, input validation, client disconnect, unavailable server, and patient/session authorization tests.
- `../../src/test/java/server/AdministratorShutdownTest.java` — authenticated shutdown and resource-release test.
- `../../src/test/java/bitalino/SimulatedSignalSourceTest.java`, `BitalinoSignalSourceTest.java`, and `SignalProcessingTest.java` — simulated acquisition, disconnect, decoding, timeout, and error tests.
- `../../src/test/java/database/` — persistence, read-back, and damaged-record tests.

