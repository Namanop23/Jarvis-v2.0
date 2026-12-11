package com.jarvis.assistant;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import com.k2fsa.sherpa.onnx.*;
import java.io.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public class JarvisVoice {

    private final Context context;
    private OfflineTts tts;
    private MediaPlayer player;
    private volatile int generation = 0;

    private final ExecutorService worker =
        Executors.newSingleThreadExecutor();

    private final Handler main =
        new Handler(Looper.getMainLooper());

    public JarvisVoice(Context context) {
        this.context = context.getApplicationContext();
    }

    private void copyAssets(String path, File target)
        throws IOException {

        String[] children = context.getAssets().list(path);

        if (children != null && children.length > 0) {
            target.mkdirs();

            for (String child : children) {
                copyAssets(path + "/" + child,
                    new File(target, child));
            }
        } else {
            try (InputStream in =
                    context.getAssets().open(path);
                 OutputStream out =
                    new FileOutputStream(target)) {

                byte[] buffer = new byte[65536];
                int n;

                while ((n = in.read(buffer)) != -1) {
                    out.write(buffer, 0, n);
                }
            }
        }
    }

    private void initialize() throws Exception {

        if (tts != null) return;

        File dir = new File(
            context.getFilesDir(), "alan_voice");

        File marker = new File(dir, ".ready");

        if (!marker.exists()) {
            copyAssets(
                "tts/vits-piper-en_GB-alan-medium", dir);
            marker.createNewFile();
        }

        OfflineTtsVitsModelConfig vits =
            new OfflineTtsVitsModelConfig();

        vits.setModel(new File(dir,
            "en_GB-alan-medium.onnx").getAbsolutePath());

        vits.setTokens(new File(dir,
            "tokens.txt").getAbsolutePath());

        vits.setDataDir(new File(dir,
            "espeak-ng-data").getAbsolutePath());

        OfflineTtsModelConfig model =
            new OfflineTtsModelConfig();

        model.setVits(vits);
        model.setNumThreads(4);
        model.setProvider("cpu");
        model.setDebug(false);

        OfflineTtsConfig config =
            new OfflineTtsConfig();

        config.setModel(model);
        config.setMaxNumSentences(1);

        tts = new OfflineTts(null, config);
    }

    public void speak(String text,
                      Runnable done,
                      Runnable failed) {

        stop();

        final int id = generation;

        worker.execute(() -> {
            try {
                initialize();

                if (id != generation) return;

                GeneratedAudio audio =
                    tts.generate(text, 0, 0.92f);

                if (id != generation) return;

                File wav = new File(
                    context.getCacheDir(),
                    "jarvis_" + id + ".wav");

                if (!audio.save(wav.getAbsolutePath())) {
                    throw new IOException("Audio save failed");
                }

                main.post(() -> {
                    if (id != generation) {
                        wav.delete();
                        return;
                    }

                    try {
                        player = new MediaPlayer();

                        player.setDataSource(
                            wav.getAbsolutePath());

                        player.setOnCompletionListener(p -> {
                            p.release();
                            player = null;
                            wav.delete();

                            if (id == generation)
                                done.run();
                        });

                        player.prepare();
                        player.start();

                    } catch (Exception e) {
                        stopPlayer();
                        wav.delete();
                        failed.run();
                    }
                });

            } catch (Exception | LinkageError e) {
                main.post(() -> {
                    if (id == generation)
                        failed.run();
                });
            }
        });
    }

    private void stopPlayer() {
        if (player != null) {
            try {
                player.release();
            } catch (Exception ignored) {}
            player = null;
        }
    }

    public void stop() {
        generation++;
        stopPlayer();
    }

    public void shutdown() {
        stop();

        worker.execute(() -> {
            if (tts != null) {
                tts.release();
                tts = null;
            }
        });

        worker.shutdown();
    }
}
