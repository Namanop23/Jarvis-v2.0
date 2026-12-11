package com.jarvis.assistant;

import android.content.Context;
import android.media.AudioRecord;
import android.media.AudioFormat;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import com.k2fsa.sherpa.onnx.*;
import java.io.File;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

final class JarvisHearing {
    interface Callback { void complete(String text); }
    private final Context context;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile int generation;
    private OfflineRecognizer engine;
    JarvisHearing(Context context) { this.context = context.getApplicationContext(); }
    boolean available() {
        try {
            for (String name : new String[]{"small.en-encoder.int8.onnx","small.en-decoder.int8.onnx","small.en-tokens.txt"}) {
                try (java.io.InputStream in = context.getAssets().open("asr/"+name)) {}
            }
            return true;
        } catch (Exception e) { return false; }
    }
    void start(Callback callback) {
        final int id = ++generation;
        worker.execute(() -> {
            String result = "";
            AudioRecord mic = null;
            try {
                if (id != generation) return;
                if (engine == null) {
                    OfflineWhisperModelConfig whisper = new OfflineWhisperModelConfig();
                    whisper.setEncoder("asr/small.en-encoder.int8.onnx");
                    whisper.setDecoder("asr/small.en-decoder.int8.onnx");
                    whisper.setLanguage("en");
                    whisper.setTask("transcribe");
                    OfflineModelConfig model = new OfflineModelConfig();
                    model.setWhisper(whisper);
                    model.setTokens("asr/small.en-tokens.txt");
                    model.setNumThreads(4);
                    model.setProvider("cpu");
                    OfflineRecognizerConfig config = new OfflineRecognizerConfig();
                    config.setModelConfig(model);
                    engine = new OfflineRecognizer(context.getAssets(), config);
                }
                if (id != generation) return;
                int min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                if (min <= 0) throw new IllegalStateException("Microphone unavailable");
                mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 6400));
                if (mic.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("Microphone unavailable");
                float[] samples = new float[16000 * 15];
                short[] chunk = new short[320];
                int count = 0, quiet = 0;
                boolean heard = false;
                mic.startRecording();
                while (id == generation && count + chunk.length <= samples.length) {
                    int n = mic.read(chunk, 0, chunk.length);
                    if (n <= 0) break;
                    double energy = 0;
                    for (int i = 0; i < n; i++) {
                        float v = chunk[i] / 32768f;
                        samples[count++] = v;
                        energy += v * v;
                    }
                    if (Math.sqrt(energy/n) > 0.008) { heard = true; quiet = 0; }
                    else quiet += n;
                    if ((heard && quiet >= 24000) || (!heard && count >= 128000)) break;
                }
                mic.stop(); mic.release(); mic = null;
                if (id == generation && heard && count > 3200) {
                    OfflineStream stream = engine.createStream();
                    try {
                        stream.acceptWaveform(java.util.Arrays.copyOf(samples, count), 16000);
                        engine.decode(stream);
                        result = engine.getResult(stream).getText().trim();
                    } finally { stream.release(); }
                }
            } catch (Exception | LinkageError e) {
                android.util.Log.w("JarvisHearing", "Offline recognition failed", e);
            } finally {
                if (mic != null) { try { mic.stop(); } catch (Exception ignored) {} mic.release(); }
            }
            final String answer = result;
            main.post(() -> { if (id == generation) callback.complete(answer); });
        });
    }
    void stop() { generation++; }
    void shutdown() {
        stop();
        worker.execute(() -> { if (engine != null) { engine.release(); engine = null; } });
        worker.shutdown();
    }
}
