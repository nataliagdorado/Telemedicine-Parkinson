# Testing Evidence Report

**System:** Telemedicine-Parkinson  
**Prepared:** 29 November 2026  
**Purpose:** Evidence of verification coverage for the required acceptance scenarios.

## Executive result

The full automated suite was run on 29 November 2026 using Temurin Java 17.0.21 and Maven 3.9.9 on Windows 11. The final run completed with **75 tests passed, 0 failures, 0 errors, and 0 skipped across 10 test suites**. A compact, durable transcript is included in `Testing_Evidence_Run_Log.txt`; the detailed Surefire text and XML reports are under `target/surefire-reports/`.

The first run exposed a Windows default-charset issue in the patient TCP client: the server uses UTF-8, while the client had used the platform default (Cp1252). `ServerConnection` was updated to use UTF-8 explicitly for both socket streams. The suite then passed with the JVM still using Cp1252 as its default, confirming that the fix does not depend on a global encoding override.

The test reports are automated log evidence, not screenshots. Existing diagrams under `../Protocols` are design/process evidence only. No physical BITalino demonstration was performed, and no real patient data was used.

## Test methodology and environment

- **Automated coverage and result:** The project is configured for JUnit 5 (`../../pom.xml`). `mvn test` ran 10 suites: 35 network tests, 14 BITalino/signal tests, 16 repository tests, 4 protocol tests, 5 tremor-analyzer tests, and 1 administrator-shutdown integration test. Total: 75 passed, no failures, errors, or skips. Suite outcomes are recorded in `Testing_Evidence_Run_Log.txt` and `target/surefire-reports/*.txt` / `TEST-*.xml`.
- **Isolated network tests:** `network.ConnectionTest` starts a local server on `127.0.0.1:9100` and directs it to a newly created temporary data directory. Its two-client test keeps both sockets open while checking that each receives a response.
- **Simulated acquisition:** `bitalino.SimulatedSignalSourceTest` generates synthetic four-channel signals and includes a scheduled simulated disconnect. `bitalino.SignalProcessingTest` and `bitalino.BitalinoSignalSourceTest` inject synthetic byte streams; they do not communicate with a physical BITalino.
- **Persistence tests:** Repository tests use JUnit temporary directories and exercise file and SQLite repositories, including closing and reopening storage.
- **Manual/hardware procedure (not performed):** With the required toolchain and hardware available, start the server and two separate patient clients using test accounts; submit a report and a monitoring session from each and verify each record remains associated with its own patient. For the hardware demonstration, connect the configured BITalino, acquire the configured four channels, verify samples reach the server, and record a controlled disconnect and recovery. Capture the client/server logs and screenshots, and record device model, channel mapping, sampling rate, and test date. Do not use real patient data.
- **Encoding fix verified:** `patient.ServerConnection` now explicitly reads and writes UTF-8 to match the server protocol. The final JUnit run used the Windows default charset (`file.encoding=Cp1252`) and passed.

## Mandatory acceptance test matrix

The “Observed result / evidence” column records actual outcomes from the final Surefire run. “Not covered” means the suite does not contain a test that demonstrates the full acceptance scenario; it does not mean the feature failed.

| # | Test scenario | Expected result | Observed result / evidence | Relevant limitations |
|---|---|---|---|---|
| 1 | **Normal connection** — Patient client connects to the hospital server. | Server accepts the TCP connection and answers the handshake with `ACK` and `CONNECTED`. | **PASS.** `testHandshakeReturnsConnectedStatus` passed. Evidence: `../../target/surefire-reports/network.ConnectionTest.txt` (35 tests, 0 failures). | Automated localhost test; no screenshot captured. |
| 2 | **BITalino acquisition** — Acquire approved signal channels. | Acquisition yields correctly mapped EMG and accelerometer samples for the selected channels. | **PASS — simulated/stream tests.** `readBlockMapsChannels`, `blockHasFourSignalsInAdcRange`, and frame-decoding tests passed. Evidence: BITalino and simulated-signal Surefire reports. | Synthetic inputs only; no Bluetooth pairing or physical BITalino acquisition was demonstrated. |
| 3 | **Data submission** — Submit symptoms and signal measurements. | Valid symptom reports and monitoring samples are acknowledged and can be read back from storage. | **PASS.** `testSymptomReportRecordedSuccessfully`, `testDoctorGetsSessionSignal`, and repository read-back tests passed. Evidence: network and database Surefire reports. | Automated test data and isolated temporary storage; no screenshot or production dataset. |
| 4 | **Two simultaneous patients** — Keep two patient clients active and exchange messages independently. | Both clients remain connected and receive responses associated with their own requests; patient data stays isolated. | **PASS — concurrent connection check.** `testConcurrentClientsHandshake` passed with both sockets open and independent `ACK`/`CONNECTED` responses. | Requests are sent sequentially while both sockets remain open; concurrent symptom submissions/monitoring are not demonstrated. |
| 5 | **Client disconnects** — One patient client disconnects while another remains connected. | The server remains available and the other client can continue exchanging messages. | **PASS.** `testServerKeepsServingClientsAfterAnotherClientDisconnects` closes one client and verifies the other still receives `ACK`/`CONNECTED`. Evidence: `network.ConnectionTest.txt` (35 tests, 0 failures). | Automated localhost test; does not simulate abrupt network loss or a physical client machine failure. |
| 6 | **Invalid patient input** — Submit incomplete or invalid patient data. | Server rejects invalid input with an appropriate error and remains operational; valid requests can still be handled. | **PASS — tested invalid cases.** Incomplete report, unknown patient, invalid role, and invalid session tests passed. Evidence: `network.ConnectionTest.txt`. | Coverage is limited to coded cases; not every validation boundary or UI feedback path is demonstrated. |
| 7 | **BITalino disconnects** — Acquisition source stops providing data during a session. | Client reports/handles the interruption, stops acquisition in a controlled way, and does not leave the session falsely marked complete. | **PASS — source-level simulation only.** `scheduledDisconnection` and `readBlockReturnsNullOnError` passed. Evidence: simulated and adapter Surefire reports. | No end-to-end controller/server test for repeated failures, patient notification, or a physical device disconnect. |
| 8 | **Server unavailable** — Client attempts to communicate after the server is unreachable. | Client surfaces a connection error without an uncontrolled application crash. | **PASS.** `testClientReportsServerUnavailableWithoutCrashing` points the client at a reserved-then-released local port and verifies connection failure is reported as `IOException`. Evidence: `network.ConnectionTest.txt`. | Covers connection refusal at startup; does not simulate a server disappearing during an active monitoring session or UI notification. |
| 9 | **Administrator shutdown** — Administrator requests a controlled server shutdown. | Server stops accepting connections, closes active client and storage resources, and releases the listening socket. | **PASS.** `AdministratorShutdownTest.authenticatedAdminShutdownReleasesClientsAndStorage` exercises authenticated `stop`, confirms active-client shutdown, listener close, signal-file flush/release, and repository closure. Evidence: `server.AdministratorShutdownTest.txt`. | Process exit is replaced with a test callback so the test JVM remains alive; server resources and authenticated console flow are exercised. |
| 10 | **Application restart** — Restart after data has been saved. | Previously stored patient and report data remain accessible after storage is closed and reopened. | **PASS — repository close/reopen.** `dataSurvivesRestart` and `losDatosSobrevivenAlReinicio` passed. Evidence: repository Surefire reports. | Repository-level persistence only; a full hospital-server process restart was not tested. |
| 11 | **Multiple-patient data separation** — Read or write data for different patients/sessions. | A patient can access only their own records and cannot write to another patient's session; records remain correctly associated. | **PASS — authorization/isolation checks.** `testGetMyRecordReturnsOnlyOwnData`, `testCannotSendDataAsAnotherPatient`, and `testCannotWriteIntoAnotherPatientsSession` passed. | Covered test paths only; no live multi-session demonstration or production dataset. |

## Evidence inventory and follow-up

Available source evidence includes:

- `../../target/surefire-reports/network.ConnectionTest.txt` and `TEST-network.ConnectionTest.xml` — 35 network tests, 0 failures in the final run.
- `../../target/surefire-reports/server.AdministratorShutdownTest.txt` and `TEST-server.AdministratorShutdownTest.xml` — authenticated shutdown and resource-release integration test passed.
- `Testing_Evidence_Run_Log.txt` — retained run summary, environment, all ten suite counts, and the encoding regression/fix.
- `../../target/surefire-reports` — all ten Surefire suite reports; 75 tests, 0 failures, 0 errors, 0 skipped.
- `../../src/test/java/network/ConnectionTest.java` — isolated server, handshake, disconnect recovery, unavailable-server handling, invalid input, two-client handshake, authorization, and data retrieval tests.
- `../../src/test/java/server/AdministratorShutdownTest.java` — authenticated admin shutdown with active client and open storage resources.
- `../../src/test/java/bitalino/SimulatedSignalSourceTest.java`, `BitalinoSignalSourceTest.java`, and `SignalProcessingTest.java` — synthetic signal, channel mapping, acquisition failure, and frame-decoding tests.
- `../../src/test/java/database/AbstractRepositoryTest.java` and `SqliteRepositoryTest.java` — repository contract and close/reopen persistence tests.
- `../../src/main/java/patient/ServerConnection.java` — explicit UTF-8 socket reader/writer, matching the server protocol.
- `../Protocols` — sequence diagrams for login, monitoring, symptom submission, doctor operations, and administration shutdown. These illustrate intended flows and are not execution captures.

Remaining acceptance evidence requires a real BITalino demonstration and a simultaneous-patient submission run. Attach dated screenshots or logs for those manual checks and document any failures or skips.
