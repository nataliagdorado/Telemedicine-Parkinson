# TremorLink

**Remote monitoring of Parkinson's disease patients with BITalino.**

A patient records physiological signals with a BITalino board at home, reports their symptoms, and sends everything to a hospital server over the network. The server stores each patient's data separately and gives the administrator a protected console to manage it.

---

## Why Parkinson's?

The main motor symptoms of Parkinson's disease, such as tremor and changes in muscle activity, can be measured objectively with low-cost sensors. Remote monitoring lets clinicians follow how these symptoms evolve between visits, without the patient having to travel to the hospital.

## Features

**Patient application (TremorLink)**
- Graphical interface for submitting self-reported symptoms
- Monitoring sessions with BITalino that the patient can stop manually or that end automatically after a set duration
- Detection of BITalino disconnections and of an unavailable server, with clear error messages and no crashes

**Hospital server**
- Handles several patients at the same time (one thread per client)
- Stores every report and recording under its own patient ID and session ID
- Keeps running when a client disconnects or a communication error occurs
- Administrator interface with a password-protected, controlled shutdown that reports the connected clients and asks for confirmation before closing

## Signals acquired

| Channel | Sensor | Purpose | Sampling rate |
|---|---|---|---|
| A1 | EMG | Muscle activity | 1000 Hz |
| A5 | Accelerometer | Tremor / movement | 1000 Hz |

Hardware: **BITalino (r)evolution Board**. Units, processing steps and transmission format are described in the [Technical Report](docs/TECHNICAL_REPORT.md).

## Architecture

```
┌────────────────────┐         TCP/IP          ┌─────────────────────┐
│  TremorLink        │  ───────────────────▶   │  Hospital Server    │
│(Patient/Doctor App)│   application protocol  │                     │
│  + BITalino (BT)   │  ◀───────────────────   │  Admin interface    │
└────────────────────┘                         │  Patient storage    │
        × N patients                           └─────────────────────┘
```

The patient app and the server are independent applications, so they can run on different computers. The communication protocol, the message format and the persistence model are documented in the [Technical Report](docs/TECHNICAL_REPORT.md).

## Quick start

**Requirements:** Java 17 or later · Maven 3.8 + · BITalino (r)evolution paired via Bluetooth · Supported OS: Windows 10/11

```bash
# Build (run from project root folder)
mvn clean package

# 1. Start the hospital server
java -jar target/TremorLink-Server.jar

# 2. Start the patient/doctor app (one per user, can be on another computer)
#The role (patient/doctor) is selected at LOGIN
java -jar target/TremorLink.jar
```
>Both applications must be launched from the project root folder, because they read 'config /config.properties'.
> To use the real BITalino, set 'signal.source =bitalino' and 'bitalino.mac' in that same file.

## Repository structure

```
├── src/main/java/...      # Patient app, server and BITalino code
├── docs/
│   ├── TECHNICAL_REPORT.md
│   ├── USER_MANUAL.pdf
│   └── ADMINISTRATOR_MANUAL.pdf
└── pom.xml
```

## Documentation

| Document | Contents |
|---|---|
| [User Manual](docs/USER_MANUAL.pdf) | How to use the TremorLink patient app |
| [Administrator Manual](docs/ADMINISTRATOR_MANUAL.pdf) | How to configure, start, monitor and shut down the server |
| [Technical Report](docs/TECHNICAL_REPORT.md) | Architecture, protocol, data format, persistence, design decisions and acceptance tests |

## Authors

- Diego Dotti Ledesma
- Natalia García Dorado
- Sarah Deb Godano

Telemedicine, Biomedical Engineering, Universidad CEU San Pablo, 2026/27