function switchPatientTab(tab) {
    const overviewEl = document.getElementById("tabOverviewContent");
    const telemetryEl = document.getElementById("tabTelemetryContent");
    const navOver = document.getElementById("navOverview");
    const navTel = document.getElementById("navTelemetry");

    if (tab === "overview") {
        overviewEl.classList.remove("hidden");
        telemetryEl.classList.add("hidden");
        navOver.classList.add("active");
        navTel.classList.remove("active");
    } else {
        overviewEl.classList.add("hidden");
        telemetryEl.classList.remove("hidden");
        navTel.classList.add("active");
        navOver.classList.remove("active");
    }
}

function onLoginError(errorMsg) {
    const statusBox = document.getElementById("statusMessage");
    statusBox.style.color = "#e02424";
    statusBox.textContent = errorMsg;
}

function enviarReporte() {
    const tremor = parseInt(document.getElementById("tremorInput").value);
    const rigidity = parseInt(document.getElementById("rigidityInput").value);
    const meds = document.getElementById("medsCheck").checked;
    const freezing = document.getElementById("freezingCheck").checked;
    const statusBox = document.getElementById("reportStatus");

    statusBox.style.color = "var(--color-accent)";
    statusBox.textContent = "Guardando...";

    if (window.javaBridge) {
        window.javaBridge.sendSymptomReport(tremor, rigidity, meds, freezing);
    }
}

function onReportResult(success) {
    const statusBox = document.getElementById("reportStatus");
    if (success) {
        statusBox.style.color = "var(--color-accent)";
        statusBox.textContent = "✓ Reporte guardado en la base de datos.";
        refreshPatientDashboard();
    } else {
        statusBox.style.color = "#e02424";
        statusBox.textContent = "Error al persistir el reporte.";
    }
}

// MODALES SUPERIORES
const MODAL_DATA = {
    specs: {
        category: "SYSTEM ARCHITECTURE & HARDWARE",
        title: "TremorLink Biomedical Specifications",
        meta: "Engineered for Movement Disorder Clinics · Revision 2026.2",
        html: `
            <p>TremorLink provides continuous tremor characterization and motor fluctuation tracking.</p>
            <ul>
                <li><strong>Biosensing Integration:</strong> Acquisition from the BITalino (r)evolution Board via Bluetooth (classic, SPP).</li>
                <li><strong>Acquisition Channels:</strong> A1 electromyography (EMG) and A5 accelerometer (ACC), sampled at 1000 Hz with 10-bit resolution.</li>
                <li><strong>Communication Protocol:</strong> TCP stream over port 9000 with atomic JSON packet routing.</li>
                <li><strong>Security & Storage:</strong> Zero-knowledge SHA-256 password salting, tokenized session validation.</li>
            </ul>
        `
    },
    protocol: {
        category: "NEUROLOGICAL PROTOCOL",
        title: "Clinical Monitoring Protocol (UPDRS-III)",
        meta: "Parkinson's Disease Assessment Standard · MDS Guidelines",
        html: `
            <p>Standard operating procedure for ambulatory patient monitoring and levodopa therapy calibration:</p>
            <ul>
                <li><strong>Daily Subjective Log:</strong> Patients record tremor severity, muscular rigidity, and sudden motor blockages (Freezing of Gait) twice daily relative to medication intake.</li>
                <li><strong>Kinematic Sessions:</strong> Sensor placement on dominant forearms for resting and postural tremor trials, scheduled during anticipated ON/OFF pharmacological transitions.</li>
                <li><strong>Algorithmic Extraction:</strong> Fast Fourier Transform (FFT) analysis centered within the Parkinsonian diagnostic tremor spectrum (3.5 Hz to 7.0 Hz).</li>
            </ul>  
        `
    },
    support: {
        category: "TECHNICAL SUPPORT",
        title: "Contact Technical Service",
        meta: "Engineering Support Team",
        html: `
    <p>If you experience any technical issues, connection drops, or sensor problems, please contact our technical support team directly:</p>
    <ul>
        <li><strong>Sarah</strong> (Hardware & BITalino Acquisition): <code>sarah.support@tremorlink.org</code></li>
        <li><strong>Diego</strong> (Server & Network Infrastructure): <code>diego.support@tremorlink.org</code></li>
        <li><strong>Natalia</strong> (Client Interface & Clinical Portal): <code>natalia.support@tremorlink.org</code></li>
    </ul>
    <div class="info-highlight-box">
        Please include your <strong>Patient or Specialist ID</strong> and the approximate time of the issue so our team can review the session logs.
    </div>
`
    }
};

function openModal(key) {
    const data = MODAL_DATA[key];
    const modal = document.getElementById("infoModal");
    if (!data || !modal) return;

    document.getElementById("modalCategory").textContent = data.category;
    document.getElementById("modalTitle").textContent = data.title;
    document.getElementById("modalMeta").textContent = data.meta;
    document.getElementById("modalBody").innerHTML = data.html;

    modal.classList.remove("hidden");
}

function closeModal() {
    const modal = document.getElementById("infoModal");
    if (modal) modal.classList.add("hidden");
}

document.addEventListener("keydown", (e) => {
    if (e.key === "Escape") {
        closeModal();
    }
});

function onCaptureFinished(sessionId, status) {
    isCapturingSignal = false;
    stopRecordingVisuals();

    const btn = document.getElementById("btnStartCapture");
    btn.textContent = "Start Signal Capture";
    btn.style.background = "var(--color-accent)";

    document.getElementById("sensorLed").style.background = "var(--color-accent)";
    document.getElementById("sensorStatusText").textContent = `Session #${sessionId} saved (${status})`;
    document.getElementById("sessionStorageBadge").innerHTML = `Saved: <strong>${sessionId}.csv (${status})</strong>`;
    document.getElementById("recordingIndicator").classList.remove("is-recording");
    document.getElementById("recordingIndicatorText").textContent =
        "Recording complete · Showing the last 5 s recorded";
    refreshPatientDashboard();
}

function onCaptureError(errMsg) {
    isCapturingSignal = false;
    stopRecordingVisuals();

    const btn = document.getElementById("btnStartCapture");
    btn.textContent = "Start Signal Capture";
    btn.style.background = "var(--color-accent)";
    document.getElementById("sensorStatusText").textContent = "Error: " + errMsg;
    document.getElementById("recordingIndicator").classList.remove("is-recording");
    document.getElementById("recordingIndicatorText").textContent =
        "Recording not active";
}


function startRecordingClock(maxDuration) {
    clearInterval(captureTimerInterval);
    const timerEl = document.getElementById("recordingTimer");
    timerEl.textContent = "00:00";

    captureTimerInterval = setInterval(() => {
        elapsedSeconds++;
        const mins = String(Math.floor(elapsedSeconds / 60)).padStart(2, "0");
        const secs = String(elapsedSeconds % 60).padStart(2, "0");
        timerEl.textContent = `${mins}:${secs}`;
    }, 1000);
}

function stopRecordingVisuals() {
    clearInterval(captureTimerInterval);
}

// ==========================================================================
// SEÑAL EN DIRECTO DURANTE LA GRABACIÓN (paciente)
// Java (Bridge.pushLiveBlock) llama a onLiveBlock ~10 veces/s con 100 muestras por canal
// ==========================================================================
const LIVE_WINDOW_SECONDS = 5;
let liveWindowSamples = 5000;   // muestras visibles por canal = fs * 5 s; se recalcula en resetLiveSignal
let liveEmg = [];
let liveAcc = [];

// Vacía la ventana al empezar una sesión nueva (la llamará onCaptureStarted en el paso 5)
function resetLiveSignal(rate) {
    liveWindowSamples = rate * LIVE_WINDOW_SECONDS;
    liveEmg = [];
    liveAcc = [];
    drawLiveSignal();
}

function onLiveBlock(emgBlock, accBlock) {
    appendToWindow(liveEmg, emgBlock);
    appendToWindow(liveAcc, accBlock);
    drawLiveSignal();
}

// Añade el bloque al final y quita del principio lo que sobre (ventana deslizante)
function appendToWindow(windowArr, block) {
    if (!block) {
        return;   // bloque sin ese canal: no se añade nada
    }
    for (let i = 0; i < block.length; i++) {
        windowArr.push(block[i]);
    }
    const excess = windowArr.length - liveWindowSamples;
    if (excess > 0) {
        windowArr.splice(0, excess);   // borra las 'excess' muestras más antiguas
    }
}

function drawLiveSignal() {
    const canvas = document.getElementById("liveSignalCanvas");
    if (!canvas) {
        return;
    }
    const ctx = canvas.getContext("2d");
    const w = canvas.width;
    const h = canvas.height;
    ctx.clearRect(0, 0, w, h);

    // Línea que separa los dos canales
    ctx.strokeStyle = "rgba(255, 255, 255, 0.12)";
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.moveTo(0, h / 2);
    ctx.lineTo(w, h / 2);
    ctx.stroke();

    drawTrace(ctx, liveEmg, 0, h / 2, w, "rgb(198, 124, 211)", "A1 · EMG (ADC)");
    drawTrace(ctx, liveAcc, h / 2, h / 2, w, "#38bdf8", "A5 · ACC (ADC)");
}

// Dibuja un canal en su franja [top, top + height] con autoescala sobre lo que se ve
function drawTrace(ctx, samples, top, height, width, color, label) {
    ctx.fillStyle = "rgba(255, 255, 255, 0.6)";
    ctx.font = "12px sans-serif";
    ctx.fillText(label, 10, top + 16);
    if (samples.length < 2) {
        return;   // con menos de 2 puntos no hay línea que dibujar
    }

    // Mínimo y máximo de la ventana (con un bucle: Math.min(...array) con miles de elementos es frágil)
    let min = samples[0];
    let max = samples[0];
    for (let i = 1; i < samples.length; i++) {
        if (samples[i] < min) {
            min = samples[i];
        }
        if (samples[i] > max) {
            max = samples[i];
        }
    }
    if (max === min) {   // señal plana: evita dividir entre 0
        max += 10;
        min -= 10;
    }

    const pad = 22;                                                   // margen arriba/abajo dentro de la franja
    const drawH = height - pad * 2;
    const stepX = width / (liveWindowSamples - 1);                    // eje de tiempo FIJO de 5 s
    const every = Math.max(1, Math.floor(samples.length / width));    // ~1 punto por píxel (5000 → 1200 px: 1 de cada 4)

    ctx.strokeStyle = color;
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    for (let i = 0; i < samples.length; i += every) {
        const x = i * stepX;
        const y = top + pad + drawH - ((samples[i] - min) / (max - min)) * drawH;
        if (i === 0) {
            ctx.moveTo(x, y);
        } else {
            ctx.lineTo(x, y);
        }
    }
    ctx.stroke();
}