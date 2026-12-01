# TremorLink – Technical Report

**Developers:** Diego Dotti Ledesma, Natalia García Dorado, Sarah Deb Godano

## 1. Introduction and objectives

TremorLink is a client–server application that connects patients with Parkinson's disease and their neurologist at a distance. From home, the patient reports motor symptoms and records physiological signals with a BITalino board; the data travel over the network to the hospital server, where the doctor can review them. This allows a continuous follow-up of the patient, and not only during the scheduled medical visits.

The system has four measurable objectives:

1. **Acquire** EMG and accelerometer signals with a BITalino board (or a simulator).
2. **Transmit** the signals and the symptom reports to the hospital server over TCP/IP.
3. **Store** every record in a patient-specific way (JSON Lines files or an SQLite database, plus one CSV file per monitoring session).
4. **Deliver** the stored information to the doctor, together with automatic tremor metrics, so that it can be reviewed and annotated.

## 2. Clinical context

- Parkinson's disease is a chronic neurodegenerative disorder caused by the loss of dopaminergic neurons. Its main motor symptoms are tremor, rigidity and bradykinesia (slowness of movement).
- TremorLink monitors two of them: **tremor** and **rigidity**.
- The typical **rest tremor** of Parkinson's disease has a frequency of **4–6 Hz**; this is the band the system checks.
- Symptoms fluctuate during the day depending on the medication (Levodopa). For this reason the symptom report records whether the medication was taken on schedule, and the protocol also accepts the time of the last dose.

## 3. Acquired signals and patient-reported data

### 3.1 BITalino signals

TremorLink uses the **BITalino (r)evolution Board**, in which every sensor is pre-wired to a fixed analog input. Only the two inputs relevant for Parkinson's disease are acquired:

| Input | Configuration index | Sensor | Clinical use | Resolution | Units stored |
| --- | --- | --- | --- | --- | --- |
| **A1** | `0` | Surface **EMG** (electrodes on the forearm) | Muscular activity – rigidity and tremor bursts | 10 bits | Raw ADC (0–1023) |
| **A5** | `4` | **Accelerometer** built into the board (1 axis) | Tremor frequency and amplitude | 10 bits | Raw ADC (0–1023) |

- `bitalino.channels=0,4` in `config/config.properties`.
- **Sampling frequency:** fixed at **1000 Hz** (`bitalino.fs=1000`). The patient cannot change it.
- **Resolution:** with 4 or fewer analog channels, BITalino sends every channel with 10 bits, including A5 (A5 and A6 only drop to 6 bits when 5 or 6 channels are acquired).
- **Communication:** Bluetooth classic (SPP, `btspp://` through BlueCove).

Conversion to physical units (applied only for the analysis; the stored values are raw):

```text
EMG (mV) = (ADC / 1024 − 0.5) · 3300 / 1009
ACC (g)  = 2 · (ADC − Cmin) / (Cmax − Cmin) − 1      (Cmin, Cmax: calibration values of the device)
```

### 3.2 Patient-reported information

In the graphical application, the patient submits a daily motor assessment with:

1. **Tremor severity** (1–5).
2. **Muscular rigidity** (1–5).
3. **Medication taken on schedule** (yes / no).
4. **Freezing of Gait episodes** (yes / no).

Scale used for tremor and rigidity: 1 = normal, 2 = very mild, 3 = mild, 4 = moderate, 5 = severe.

The protocol and the server also accept two optional fields: the **time of the last dose** (`lastDoseTime`, no later than the report and at most 24 h before it) and **free-text notes** (up to 500 characters). The date and time of the report are added automatically, and the patient identifier is taken from the authenticated session.

## 4. System architecture

TremorLink is a client–server system over TCP/IP sockets with three roles: **PATIENT**, **DOCTOR** and **ADMIN**. The patient/doctor application and the hospital server are independent programs and can run on different computers.

```mermaid
flowchart LR
    BIT["BITalino board<br/>A1 EMG · A5 ACC"] -- "Bluetooth (SPP)" --> APP
    subgraph APP["TremorLink.jar (patient / doctor)"]
        UI["Web UI<br/>HTML · CSS · JS"] <--> BR["Bridge"]
        BR --> MSC["MonitoringSessionController"]
    end
    BR -- "TCP 9000 · JSON lines" --> SRV
    MSC -- "TCP 9000 · SAMPLE_BLOCK" --> SRV
    subgraph SRV["TremorLink-Server.jar (hospital)"]
        CH["ClientHandler<br/>(1 thread per client)"] --> CR["CommandRouter"]
        CR --> REPO["Repository<br/>File / SQLite"]
        CR --> SIG["FileSignalStore<br/>CSV"]
        ADM["AdminConsole +<br/>ServerAdminFrame"] --> SC["ShutdownCoordinator"]
    end
    REPO --> DATA[("data/")]
    SIG --> DATA
```

### 4.1 Source code organisation

```text
src/
├── main/
│   ├── java/
│   │   ├── common/   Message, MessageCodec, ErrorCode, ProtocolException, Role, Config,
│   │   │             SampleBlock, SessionInfo, SessionStatus,
│   │   │             SymptomReport, SymptomValidator, SymptomCatalog
│   │   ├── patient/  SignalSource, BitalinoSignalSource, SimulatedSignalSource,
│   │   │   │         MonitoringSessionController, ServerConnection,
│   │   │   │         SignalProcessor, TremorAnalyzer
│   │   │   └── bitalino/  BITalino, Frame, BITalinoException, BITalinoErrorTypes
│   │   ├── doctor/   DoctorService
│   │   ├── server/   HospitalServer, ClientHandler, ClientRegistry, CommandRouter,
│   │   │   │         SessionManager, AdminAuth, AdminConsole, ServerAdminFrame,
│   │   │   │         ShutdownCoordinator
│   │   │   └── data/ Repository, FileRepository, SqliteRepository, SignalStore,
│   │   │             FileSignalStore, Patient, ClinicalNote,
│   │   │             IdGenerator, SeedData, RepositoryException
│   │   └── ui/       AppLauncher, DesktopApp, Bridge
│   └── resources/
│       ├── schema.sql
│       └── web/      index.html, css/ (base.css, workspace.css), js/ (auth.js, patient.js, doctor.js)
└── test/java/        bitalino/, database/, network/, protocol/, server/
```

### 4.2 Modules

- **Shared protocol and domain (`common`)** – message envelope (`Message`) and its JSON encoder (`MessageCodec`, Gson), error codes, roles, external configuration (`Config`), domain objects (`SampleBlock`, `SessionInfo`, `SymptomReport`) and the symptom validation rules (`SymptomValidator`, `SymptomCatalog`). It is used by both the client and the server.
- **Desktop client (`ui` + `resources/web`)** – JavaFX application (`AppLauncher`, `DesktopApp`) that embeds a WebView with the HTML/CSS/JavaScript interface. The same program is used by patients and doctors; the role is chosen on the login screen.
- **Acquisition and signal processing (`patient`, `patient.bitalino`)** – the `SignalSource` interface has two implementations: `BitalinoSignalSource` (real board, through the `BITalino` driver) and `SimulatedSignalSource` (synthetic signals). `MonitoringSessionController` runs the recording in a background thread and streams the blocks to the server through its own `ServerConnection`. `SignalProcessor` and `TremorAnalyzer` compute the tremor metrics.
- **Doctor services (`doctor`)** – `DoctorService` analyses a stored session with `TremorAnalyzer` and prepares the metrics and the reduced waveform (≈600 points) shown in the doctor's signal inspector. The doctor's screens themselves are part of the web interface.
- **Hospital server (`server`)** – `HospitalServer` accepts TCP connections and starts one `ClientHandler` thread per client. `SessionManager` authenticates users and issues session tokens, and `CommandRouter` validates and executes every request. `AdminConsole` (text) and `ServerAdminFrame` (Swing window) provide the administrator interface, including the registration of new patients; `AdminAuth` checks the administrator password and `ShutdownCoordinator` performs the controlled shutdown.
- **Persistence (`server.data`)** – the `Repository` interface has two implementations, `FileRepository` (JSON Lines files) and `SqliteRepository` (SQLite database created from `schema.sql`). The raw signals are always stored as CSV files by `FileSignalStore`.

### 4.3 Desktop client layers

1. **Presentation layer (web UI):** HTML5, CSS3 and JavaScript running inside the JavaFX WebView.
2. **Bridge layer (`ui.Bridge`):** a Java object injected into JavaScript as `window.javaBridge`. Every user action runs in a background thread, so that the interface never freezes during network calls; results are returned to the page with `Platform.runLater()`. All requests on the Bridge's socket go through a single synchronized method, so each request receives its own response, and a failed connection is closed and reopened automatically on the next request.
3. **Streaming layer (`MonitoringSessionController`):** during a recording, a dedicated TCP connection and a dedicated thread read blocks from the `SignalSource` and send them to the server, independently of the rest of the interface. Each block is passed to the interface only after the server has acknowledged it, and the page draws it as a live signal.

## 5. Class diagram

```mermaid
classDiagram
    class SignalSource {
        <<interface>>
        +connect(mac, samplingRate) boolean
        +startAcquisition(channels) boolean
        +readBlock(n, sessionId) SampleBlock
        +stopAcquisition()
        +disconnect()
    }
    class BitalinoSignalSource
    class SimulatedSignalSource
    class BITalino
    class MonitoringSessionController {
        +run()
        +cancelRecording()
    }
    class ServerConnection
    class SampleBlock {
        sessionId
        emgSamples : List~Integer~
        accSamples : List~Integer~
    }
    class TremorAnalyzer {
        +addBlock(SampleBlock)
        +analyze(calibration) Result
    }
    class DoctorService
    class Bridge
    SignalSource <|.. BitalinoSignalSource
    SignalSource <|.. SimulatedSignalSource
    BitalinoSignalSource --> BITalino
    MonitoringSessionController --> SignalSource
    MonitoringSessionController --> ServerConnection
    MonitoringSessionController ..> SampleBlock
    Bridge --> MonitoringSessionController
    Bridge --> DoctorService
    DoctorService --> TremorAnalyzer
    TremorAnalyzer ..> SampleBlock

    class HospitalServer
    class ClientHandler
    class ClientRegistry
    class SessionManager
    class CommandRouter
    class ShutdownCoordinator
    class Repository {
        <<interface>>
    }
    class FileRepository
    class SqliteRepository
    class SignalStore {
        <<interface>>
    }
    class FileSignalStore
    HospitalServer --> ClientRegistry
    HospitalServer --> ShutdownCoordinator
    HospitalServer ..> ClientHandler : creates one per client
    ClientHandler --> CommandRouter
    CommandRouter --> SessionManager
    CommandRouter --> Repository
    CommandRouter --> SignalStore
    Repository <|.. FileRepository
    Repository <|.. SqliteRepository
    SignalStore <|.. FileSignalStore
    ShutdownCoordinator --> ClientRegistry
```

## 6. Application protocol

### 6.1 Transport, format and message boundaries

- **Transport:** TCP/IP (port 9000 by default, `server.port`), so that clinical data arrive complete and in order.
- **Encoding:** JSON (Gson), UTF-8.
- **Message boundary:** one JSON object per line; every message ends with `\n`.
- **Envelope fields:** `type`, `requestId`, `patientId`, `status`, `timeStamp` and `data` (key–value map with the parameters). Every response repeats the `requestId` of its request.
- **Responses:** `ACK` (with a `status`), a specific response type (e.g. `LOGIN_RESPONSE`), or `ERROR` with a `code` and a human-readable `error` message.

Example (one line on the wire):

```json
{"type":"SAMPLE_BLOCK","requestId":"req-block-42","patientId":"P001","data":{"sessionToken":"…","sessionId":"SES-…","firstSeq":1500,"samplingRateHz":1000,"units":"ADC_10bit","emg":[512,515,…],"acc":[530,534,…]}}
```

### 6.2 Commands

| Command | Role | Purpose |
| --- | --- | --- |
| `HELLO` | any | Opens the conversation |
| `PING` | any | Checks that the server is alive |
| `LOGIN` | any | Authenticates a patient or the doctor; returns a `sessionToken` |
| `LOGOUT` | any | Invalidates the session token |
| `SYMPTOM_REPORT` | patient | Stores a symptom report |
| `START_MONITORING` | patient | Opens a monitoring session (sampling rate, channels, optional notes); returns a `sessionId` |
| `SAMPLE_BLOCK` | patient | Sends a block of samples (`emg`, `acc`) of an open session |
| `STOP_MONITORING` | patient | Closes a session with its end reason (`USER`, `TIMEOUT`, `DEVICEERROR`, `CONNECTIONLOST`) |
| `GET_MY_RECORD` | patient | Returns the patient's own profile, reports and sessions |
| `UPDATE_PROFILE` | patient | Updates the patient's name and medication schedule |
| `LIST_PATIENTS` | doctor | Lists all registered patients |
| `GET_PATIENT_RECORD` | doctor | Returns the profile, reports, sessions and notes of a patient |
| `ADD_CLINICAL_NOTE` | doctor | Adds a clinical observation (original data are never modified) |
| `GET_SESSION_SIGNAL` | doctor | Returns the stored samples and metadata of a session |

Every command except `HELLO`, `PING`, `LOGIN` and `LOGOUT` requires a valid `sessionToken`, and the server checks that the token's role is allowed to use the command. The patient identifier is taken from the token, so a patient can never write into another patient's record or session.

### 6.3 Error codes

| Code | Meaning |
| --- | --- |
| `BAD_REQUEST` | Malformed JSON or empty line |
| `UNSUPPORTED_TYPE` | Unknown command |
| `MISSING_FIELD` | A required field is missing (e.g. a sample block without `emg` or `acc`) |
| `INVALID_FIELD` | A field has an invalid value (level out of 1–5, sampling rate not in {1, 10, 100, 1000}, channels of different length, wrong `firstSeq`…) |
| `UNAUTHENTICATED` | Missing, invalid or expired session token |
| `FORBIDDEN` | The role is not allowed to use the command, or the data belong to another patient |
| `UNKNOWN_PATIENT` | The patient does not exist |
| `UNKNOWN_SESSION` | The monitoring session does not exist or is not open |
| `STORAGE_ERROR` | The data could not be stored |

**Malformed, incomplete or unsupported messages** are answered with an `ERROR` and the connection stays open. **If a connection is interrupted**, the server closes that client's open monitoring session as `INCOMPLETE` (the samples already received are kept) and continues serving the other clients.

### 6.4 Sequence diagrams

**Login and symptom report**

```mermaid
sequenceDiagram
    participant UI as TremorLink (Bridge)
    participant S as Server (CommandRouter)
    participant R as Repository
    UI->>S: HELLO
    S-->>UI: ACK
    UI->>S: LOGIN {id, password, role}
    S->>S: SessionManager checks salt + SHA-256 hash
    S-->>UI: LOGIN_RESPONSE {sessionToken, role}
    UI->>S: SYMPTOM_REPORT {sessionToken, tremor, rigidity, medication, freezing}
    S->>S: SymptomValidator
    S->>R: saveSymptomReport
    S-->>UI: ACK (RECORDED) or ERROR {code}
```

**BITalino monitoring session**

```mermaid
sequenceDiagram
    participant UI as Bridge
    participant M as MonitoringSessionController
    participant B as BITalino (A1 + A5)
    participant S as Server
    participant F as FileSignalStore (CSV)
    UI->>S: START_MONITORING {1000 Hz, channels [0,4]}
    S->>F: create CSV file
    S-->>UI: ACK {sessionId}
    UI->>M: start recording thread
    loop every 100 ms until the duration is reached or Stop is pressed
        M->>B: read 100 samples
        M->>S: SAMPLE_BLOCK {firstSeq, emg[100], acc[100]}
        S->>F: append rows and flush
        S-->>M: ACK
    end
    M->>S: STOP_MONITORING {reason}
    S-->>M: ACK (COMPLETED or INCOMPLETE)
```

**Doctor review**

```mermaid
sequenceDiagram
    participant D as TremorLink (doctor)
    participant S as Server
    D->>S: LOGIN {doctor}
    S-->>D: LOGIN_RESPONSE {sessionToken, role DOCTOR}
    D->>S: LIST_PATIENTS
    S-->>D: patients
    D->>S: GET_PATIENT_RECORD {patientId}
    S-->>D: profile, reports, sessions, notes
    D->>S: GET_SESSION_SIGNAL {sessionId}
    S-->>D: emg[], acc[], samplingRateHz, units, start time
    D->>D: DoctorService + TremorAnalyzer compute the metrics
    D->>S: ADD_CLINICAL_NOTE {patientId, observation}
    S-->>D: ACK
```

**Administrator shutdown**

```mermaid
sequenceDiagram
    participant A as Administrator
    participant C as AdminConsole / ServerAdminFrame
    participant SC as ShutdownCoordinator
    A->>C: stop (or Safe Server Shutdown)
    C->>C: reports the number of connected clients
    C->>A: asks for the password
    A->>C: password
    C->>C: AdminAuth verifies salt + SHA-256 hash
    alt clients connected
        C->>A: confirm shutdown? (y/n)
    end
    C->>SC: stopServer()
    SC->>SC: close ServerSocket, close client sockets
    SC->>SC: wait up to 5 s per client thread (open sessions saved as INCOMPLETE)
    SC->>SC: close CSV files and the repository
```

## 7. Server and concurrency

- **One thread per client:** each accepted connection is served by its own `ClientHandler`, so at least two patients (and the doctor) can work at the same time, each with independent sessions.
- **Shared data are protected:**
  - `SessionManager` and `ClientRegistry` use `ConcurrentHashMap`.
  - There is a single repository instance, and its methods are `synchronized`.
  - Each monitoring session has its own lock to write its CSV file, so two patients can record in parallel without blocking each other.
- **Authentication:** passwords are checked against a salted hash; on success the server returns a random session token. If the same user logs in again, the previous token is invalidated.
- **Client failures:** a disconnection or communication error only ends that client's `ClientHandler`; the server and the other clients are not affected.
- **Controlled shutdown:** protected by the administrator password; if clients are connected, the server reports how many and asks for confirmation. It then closes the `ServerSocket`, closes the client sockets, waits up to 5 s for each client thread, saves any open session as `INCOMPLETE`, closes the CSV files and the repository.

## 8. Monitoring sessions and signal processing

### 8.1 Sessions

- **Duration:** chosen on screen by the patient (15, 30 or 60 s). The session ends automatically when the duration is reached (`TIMEOUT`) or earlier when the patient presses *Stop Recording* (`USER`). Start and end times are recorded.
- **Blocks:** 100 samples per `SAMPLE_BLOCK`; at 1000 Hz this is 100 ms of signal and 10 messages per second. Each block carries `firstSeq` (index of its first sample), so the server detects lost or repeated blocks.
- **Transmission strategy:** raw ADC samples are transmitted and stored, together with the metadata needed to interpret them (patient, session, sampling rate, channels, units, timestamps). Derived metrics are computed on demand, so the original data are never altered.
- **Session status:**
  - `RECORDING` while the session is open.
  - `COMPLETED` when it ends by `USER` or `TIMEOUT`.
  - `INCOMPLETE` when it is interrupted: BITalino disconnection (`DEVICEERROR`), lost connection with the server (`CONNECTIONLOST`) or server shutdown.
- **BITalino disconnection:** the driver gives up a read after `bitalino.readTimeoutMs` (3 s) without data; after 3 consecutive failed reads, the session is stopped, reported to the patient and saved as `INCOMPLETE` with every sample received until then.
- **Recovery:** if the server stopped abruptly, any session left as `RECORDING` is marked `INCOMPLETE` at the next start-up.

### 8.2 Tremor analysis (`TremorAnalyzer`)

1. The accelerometer signal (A5) is downsampled from 1000 Hz to 100 Hz by averaging groups of 10 samples (enough for a tremor below 15 Hz).
2. The mean is subtracted, removing gravity and the resting offset, so only the oscillation remains.
3. The **power spectrum** is computed with the DFT between **1 and 15 Hz in steps of 0.1 Hz**; the frequency with the highest power is the **dominant tremor frequency**. It is flagged when it falls within the **4–6 Hz** rest-tremor band.
4. A minimum of **2 s** of signal is required, and frequencies above the Nyquist limit of the downsampled signal are not considered.
5. **Tremor amplitude:** RMS of the centred accelerometer signal, converted to g with the calibration values.
6. **Muscular activity:** RMS of the EMG (A1) in mV.

### 8.3 Simulated signal

`SimulatedSignalSource` generates the same two channels as the board: a **5 Hz tremor** with noise on the accelerometer channel and EMG bursts synchronised with the tremor. It can also simulate a device disconnection, which is used to test the error handling without hardware.

## 9. Persistence

The storage is selected in `config/config.properties` without changing the code:

| `storage` | Patients, reports, sessions and clinical notes | Signals |
| --- | --- | --- |
| `file` | JSON Lines files in `data/`: `patients.jsonl`, `symptoms.jsonl`, `sessions.jsonl`, `notes.jsonl` (one JSON object per line) | CSV files in `data/signals/` |
| `sqlite` | SQLite database `data/telemed.db`, tables `patients`, `sessions`, `symptom_reports`, `clinical_notes` (with foreign keys, `CHECK` constraints and indexes by patient) | CSV files in `data/signals/` |

**Signal files:** one CSV per session, named `<patientId>_<yyyyMMdd_HHmmss>_<sessionId>.csv`. The header documents the data, followed by the columns `nSeq,t_s,EMG,ACC` with the raw ADC values:

```text
# patientId=P001
# session=SES-…; start=2026-11-30T10:15:02; fs=1000 Hz; channels=[0, 4]
# channels: EMG=A1 ACC=A5
# units=ADC_10bit: raw BITalino ADC values (0-1023), no processing applied
# EMG(mV) = (ADC/1024 - 0.5) * 3300 / 1009 ; ACC(g, 1 axis) = 2*(ADC - Cmin)/(Cmax - Cmin) - 1 (Cmin, Cmax: calibration of each device)
# t_s = seconds since start (nSeq / fs); absolute time = start + t_s
nSeq,t_s,EMG,ACC
0,0.000,512,530
```

**Design decisions:**

- Signals are kept in CSV in both modes: they are large time series that are only appended, and a CSV can be opened with any tool (Excel, Python, MATLAB).
- Every block is flushed to disk as soon as it arrives, so a disconnection never loses the samples already received.
- New records are appended. When a record changes (e.g. the end of a session), the file is first written to a temporary copy and then replaced atomically, so a failure cannot corrupt the existing data. A half-written last line is ignored when reading.
- **Identifiers:** patient IDs (P001…) are assigned by the hospital: `SeedData` creates the demo patients P001–P004, and the administrator registers new ones with the *Add Patient* button, which suggests the next free ID and rejects duplicates. Report, session and note IDs are random UUIDs with a prefix (`REP-`, `SES-`, `NOTE-`), unique even after a restart.

## 10. User interfaces

- **Patient (TremorLink, JavaFX + web UI):** symptom report, history of the last records, clinical summary (average tremor, rigidity and adherence), profile editing (name and medication schedule) and BITalino recording, with a live view of the last 5 s of EMG and accelerometer signal while recording.
- **Doctor (same application, doctor role):** list of all registered patients with search, clinical record of each patient (profile, symptom logs, sessions), signal inspector for each recording (EMG and accelerometer waveforms with the dominant tremor frequency, accelerometer RMS and EMG RMS) and clinical observations, either general or linked to a report or session.
- **Server administrator:** Swing window *"TremorLink · Hospital Server Admin Console"* (active client sockets and recorded sessions, refreshed every 2 s, the *Add Patient* button to register a new patient with an initial password, and the *Safe Server Shutdown* button) and a text console with the commands `status`, `clients`, `stop` and `help`.

## 11. Security

- Passwords (administrator, doctor and patients, including those set with *Add Patient*) are never stored in plain text: they are stored as a **SHA-256 hash with a random 16-byte salt** and compared with `MessageDigest.isEqual` (constant-time comparison).
- The administrator and doctor credentials are read from `config/config.properties` (salt + hash), not hardcoded in the source code.
- The server never trusts the client: it validates every field again (`SymptomValidator`, accepted sampling rates, channel lengths, `firstSeq`), takes the patient identity from the session token and checks the role of every command.
