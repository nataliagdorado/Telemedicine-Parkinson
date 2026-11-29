//analisis del temblor de una sesion de monitorizacion
package patient;

import common.SampleBlock;
import java.util.ArrayList;
import java.util.List;

public class TremorAnalyzer {
    //Rangos tipicos ed temblor en reposo en el parkinson= 4-6 oscilaciones por segundo
    //EMG= cada valor de ADC se pasa a microvoltios con la formula de sensor de BITalino y se suma a su cuadrado y se cuenta
    //Acelerometro= se suma cada valor de grupo actual y cuando el grupo llega a 10 muestras se guarda la medi ade esas 10 en la lista aac y se empieza otrao grupo--> diezmado 1000 a 100
    //RMS= raiz de la media de los cuadrador= actividad muscular que hubo en total
    public static final double REST_TREMOR_MIN_HZ = 4.0;
    public static final double REST_TREMOR_MAX_HZ = 6.0;

    //evitar Nyquist
    private static final int ANALYSIS_RATE_HZ = 100;
    //Temblor entre 1 y 15 subiendo de 0.1 en 0.1
    private static final double MIN_HZ = 1.0;
    private static final double MAX_HZ = 15.0;
    private static final double STEP_HZ = 0.1;
    //Sesion con menos de 2 segundos de señal no se usa
    private static final double MIN_SECONDS = 2.0;

    private final int samplingRateHz; //frecuencia real
    private final int original;      // muestras en una
    private final double analysisRateHz; //frecuencia post-reducciom


    private final List<Double> acc = new ArrayList<>(); //acelerometro reducido
    private double partialAcc;      //suma del grupo que se llena
    private int partialCount; // muestras que se llleva ese grupo


    private double emgSumSquaresMv; // suma de emg en microvoltios cuadrados de todas las muestras --> RMS
    private long emgCount; //muestras de EMG sumadas



    public TremorAnalyzer(int samplingRateHz) {
        this.samplingRateHz = Math.max(1, samplingRateHz);
        this.original = Math.max(1, this.samplingRateHz / ANALYSIS_RATE_HZ);
        this.analysisRateHz = (double) this.samplingRateHz / original;
    }

    //Va acumulando la señal--> Llama una vez por bloque de 100 muestras que llegan durante cada sesion
    //Si el bloque llega vació o le falta un canal se ignora en vez de fallar


    public void addBlock(SampleBlock block) {
        if (block == null || block.getEmgSamples() == null || block.getAccSamples() == null) {
            return;
        }
        int n = Math.min(block.getEmgSamples().size(), block.getAccSamples().size());
        //Numero de muestras por bloque, se toma el minimo de los dos canales por seguridad para no salirse de ninguna lista
        for (int i = 0; i < n; i++) {
            double emgMv = SignalProcessor.adcToEmgMiliVolts(block.getEmgSamples().get(i));
            emgSumSquaresMv += emgMv * emgMv;
            emgCount++;

            partialAcc += block.getAccSamples().get(i);
            partialCount++;
            if (partialCount == original) {
                acc.add(partialAcc / original);
                partialAcc = 0;
                partialCount = 0;
            }
        }
    }


    public Result analyze(int[] accCalibration) {
        double seconds = acc.size() / analysisRateHz;
        double emgRms = emgCount == 0 ? Double.NaN : Math.sqrt(emgSumSquaresMv / emgCount);

        double[] a = centered(acc);
        double accRmsAdc = Math.sqrt(meanSquare(a));

        double accRmsG = Double.NaN;
        if (accCalibration != null && accCalibration.length == 2 && accCalibration[1] > accCalibration[0]) {
            accRmsG = accRmsAdc * SignalProcessor.accAdcStepToG(accCalibration[0], accCalibration[1]);
        }

        double dominantHz = Double.NaN;
        double maxHz = Math.min(MAX_HZ, analysisRateHz / 2 - STEP_HZ);   //no se puede ver por encima de fs/2 (Nyquist)
        if (seconds >= MIN_SECONDS && maxHz >= MIN_HZ) {
            double bestPower = -1;
            for (double f = MIN_HZ; f <= maxHz + 1e-9; f += STEP_HZ) {
                //Potencia del acelerometro a la frecuencia f: la frecuencia con mas potencia es la del temblor
                double power = powerAt(a, f);
                if (power > bestPower) {
                    bestPower = power;
                    dominantHz = f;
                }
            }
        }
        return new Result(seconds, dominantHz, accRmsAdc, accRmsG, emgRms);
    }

    //Resta la media (quita la gravedad y el nivel de reposo: solo interesa la oscilacion)
    private static double[] centered(List<Double> values) {
        double[] out = new double[values.size()];
        double mean = 0;
        for (double v : values) mean += v;
        mean = values.isEmpty() ? 0 : mean / values.size();
        for (int i = 0; i < out.length; i++) out[i] = values.get(i) - mean;
        return out;
    }

    private static double meanSquare(double[] values) {
        if (values.length == 0) return 0;
        double sum = 0;
        for (double v : values) sum += v * v;
        return sum / values.length;
    }

    //Potencia de la senal a la frecuencia f: un punto de la transformada de Fourier, |X(f)|^2
    private double powerAt(double[] signal, double f) {
        double re = 0, im = 0;
        for (int n = 0; n < signal.length; n++) {
            double angle = 2 * Math.PI * f * n / analysisRateHz;
            re += signal[n] * Math.cos(angle);
            im -= signal[n] * Math.sin(angle);
        }
        return re * re + im * im;
    }

    /** Resultados del analisis de una sesion. */
    public static final class Result {
        private final double analysedSeconds;
        private final double dominantFrequencyHz;   //NaN si la sesion es demasiado corta
        private final double accRmsAdc;
        private final double accRmsG;               //NaN si no hay calibracion
        private final double emgRmsMillivolts;

        Result(double analysedSeconds, double dominantFrequencyHz, double accRmsAdc, double accRmsG, double emgRmsMillivolts) {
            this.analysedSeconds = analysedSeconds;
            this.dominantFrequencyHz = dominantFrequencyHz;
            this.accRmsAdc = accRmsAdc;
            this.accRmsG = accRmsG;
            this.emgRmsMillivolts = emgRmsMillivolts;
        }

        public double getAnalysedSeconds()     { return analysedSeconds; }
        public double getDominantFrequencyHz() { return dominantFrequencyHz; }
        public double getAccRmsAdc()           { return accRmsAdc; }
        public double getAccRmsG()             { return accRmsG; }
        public double getEmgRmsMillivolts()    { return emgRmsMillivolts; }

        public boolean hasFrequency() { return !Double.isNaN(dominantFrequencyHz); }

        public boolean isInRestTremorBand() {
            return hasFrequency() && dominantFrequencyHz >= REST_TREMOR_MIN_HZ && dominantFrequencyHz <= REST_TREMOR_MAX_HZ;
        }

        /** Texto del resumen que se muestra al paciente al terminar la sesion. */
        public String toSummary() {
            StringBuilder sb = new StringBuilder();
            sb.append("---------SESSION SUMMARY (informative, not a diagnosis)---------\n");
            sb.append(String.format("Analysed signal:        %.1f s%n", analysedSeconds));
            if (hasFrequency()) {
                sb.append(String.format("Dominant tremor freq.:  %.1f Hz %s%n", dominantFrequencyHz,
                        isInRestTremorBand() ? "(within the 4-6 Hz rest tremor range)" : "(outside the 4-6 Hz rest tremor range)"));
            } else {
                sb.append("Dominant tremor freq.:  not available (session shorter than 2 s)\n");
            }
            if (Double.isNaN(accRmsG)) {
                sb.append(String.format("Tremor amplitude (RMS): %.1f ADC units (no accelerometer calibration)%n", accRmsAdc));
            } else {
                sb.append(String.format("Tremor amplitude (RMS): %.3f g%n", accRmsG));
            }
            if (!Double.isNaN(emgRmsMillivolts)) {
                sb.append(String.format("Muscle activity (EMG RMS): %.3f mV%n", emgRmsMillivolts));
            }
            sb.append("-----------------------------------------------------------------");
            return sb.toString();
        }
    }
}