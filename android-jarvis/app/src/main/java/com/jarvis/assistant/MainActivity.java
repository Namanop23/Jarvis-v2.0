package com.jarvis.assistant;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.Manifest;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.*;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.RecognitionListener;
import android.speech.tts.TextToSpeech;
import java.util.Locale;
import java.util.ArrayList;
import java.io.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private TextToSpeech voice;
    private JarvisVoice neuralVoice;
    private JarvisHearing hearing;
    private boolean useWhisper;
    private SpeechRecognizer recognizer;
    private boolean listening = false;
    private int micRetries = 0;
    private TextView status;
    private LocalAI ai;
    private Button activate;
    private Button importModel;
    private boolean ready = false;
    private volatile boolean modelReady = false;
    private boolean busy = false;
    private boolean continuousMode = false;
    private int responseId = 0;
    private String conversation = "";
    private String lastSources = "";

    private final ExecutorService worker =
        Executors.newSingleThreadExecutor();

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        stopService(new Intent(this, JarvisService.class));
        neuralVoice = new JarvisVoice(this);
        hearing = new JarvisHearing(this);
        getSharedPreferences("jarvis_live", MODE_PRIVATE)
            .edit().remove("search_key").apply();

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(32, 48, 32, 48);
        layout.setBackgroundColor(
            Color.parseColor("#050B14"));

        TextView title = new TextView(this);
        title.setText("J.A.R.V.I.S.");
        title.setTextSize(42);
        title.setTextColor(Color.CYAN);
        title.setTypeface(Typeface.MONOSPACE);
        title.setGravity(Gravity.CENTER);

        status = new TextView(this);
        status.setText("INITIALIZING SYSTEM");
        status.setTextColor(Color.WHITE);
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 30, 0, 50);

        importModel = new Button(this);
        importModel.setText("IMPORT AI MODEL");

        activate = new Button(this);
        activate.setText("ACTIVATE JARVIS");

        Button stop = new Button(this);
        stop.setText("STOP SPEAKING");

        layout.addView(title);

        reactor = new JarvisReactor(this);
        int reactorSize = (int)(220 *
            getResources().getDisplayMetrics().density);
        layout.addView(reactor,
            new LinearLayout.LayoutParams(
                reactorSize, reactorSize));
layout.addView(status);
        layout.addView(importModel);
        layout.addView(activate);
        layout.addView(stop);
        Button background = new Button(this);
        background.setText("START BACKGROUND JARVIS");
        layout.addView(background);
        Button guardian = new Button(this);
        guardian.setText("VERIFY DEVICE OWNER");
        layout.addView(guardian);
        guardian.setOnClickListener(v -> {
            android.app.KeyguardManager km = getSystemService(android.app.KeyguardManager.class);
            Intent auth = km.createConfirmDeviceCredentialIntent("JARVIS Guardian", "Verify your identity");
            if (auth != null) startActivityForResult(auth, 401);
            else status.setText("Set a secure screen lock in Android settings first.");
        });
        background.setOnClickListener(v -> {
            if (busy || !modelReady) { status.setText("Wait for AI model to load."); return; }
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 100); return;
            }
            if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 101); return;
            }
            continuousMode = false;
            hearing.stop();
            if (recognizer != null) recognizer.cancel();
            neuralVoice.stop();
            voice.stop();
            startForegroundService(new Intent(this, JarvisService.class));
            finish();
        });
        Switch hearingSwitch = new Switch(this);
        hearingSwitch.setText("Offline Whisper (experimental)");
        hearingSwitch.setTextColor(Color.WHITE);
        hearingSwitch.setEnabled(hearing.available());
        hearingSwitch.setOnCheckedChangeListener((button, checked) -> {
            continuousMode = false;
            listening = false;
            if (recognizer != null) recognizer.cancel();
            hearing.stop();
            useWhisper = checked;
            status.setText("Press Activate Jarvis to begin.");
        });
        layout.addView(hearingSwitch);

        Button sourcesButton = new Button(this);
        sourcesButton.setText("VIEW SOURCES");
        layout.addView(sourcesButton);

        sourcesButton.setOnClickListener(v -> {
            TextView sourceView = new TextView(this);
            sourceView.setPadding(24, 24, 24, 24);
            sourceView.setAutoLinkMask(
                android.text.util.Linkify.WEB_URLS);
            sourceView.setText(lastSources.isEmpty()
                ? "No online sources available." : lastSources);

            ScrollView scroll = new ScrollView(this);
            scroll.addView(sourceView);

            new android.app.AlertDialog.Builder(this)
                .setTitle("Information Sources")
                .setView(scroll)
                .setPositiveButton("Close", null)
                .show();
        });


        ScrollView mainScroll = new ScrollView(this);
        mainScroll.setFillViewport(true);
        mainScroll.addView(layout);
        setContentView(mainScroll);

        voice = new TextToSpeech(this, result -> {
            if (result == TextToSpeech.SUCCESS) {
                voice.setLanguage(Locale.UK);
                voice.setPitch(0.85f);
                voice.setSpeechRate(0.9f);
                ready = true;

                voice.setOnUtteranceProgressListener(
                    new android.speech.tts.UtteranceProgressListener() {
                        @Override
                        public void onStart(String id) {}

                        @Override
                        public void onDone(String id) {
                            runOnUiThread(() -> {
                                if (reactor != null)
                                    reactor.setState("standby");
                                if (continuousMode && !busy
                                    && !isFinishing() && !isDestroyed()
                                    && hasWindowFocus()) {
                                    startListening();
                                }
                            });
                        }

                        @Override
                        public void onError(String id) {
                            runOnUiThread(() -> {
                                if (reactor != null)
                                    reactor.setState("standby");
                            });
                        }
                    });
            }
        });

        try {
            ai = new LocalAI();
            status.setText("IMPORT AI MODEL TO BEGIN");
        } catch (LinkageError e) {
            status.setText("AI ENGINE ERROR: " + e.getMessage());
            activate.setEnabled(false);
            importModel.setEnabled(false);
            return;
        }

        importModel.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.setType("*/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(intent, 300);
        });

        activate.setOnClickListener(v -> {
            if (!modelReady || busy) {
                status.setText("AI MODEL NOT READY");
                return;
            }

            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{
                    Manifest.permission.RECORD_AUDIO
                }, 100);
                return;
            }

            continuousMode = true;
            micRetries = 0;
            startListening();
        });

        stop.setOnClickListener(v -> {
            if (recognizer != null) recognizer.cancel();
            hearing.stop();
            listening = false;
            continuousMode = false;
            if (reactor != null) reactor.setState("standby");
            responseId++;
            if (neuralVoice != null) neuralVoice.stop();
        if (voice != null) voice.stop();
            status.setText("STANDBY");
        });

        File model = new File(getFilesDir(), "jarvis.gguf");

        if (model.exists()) {
            loadModel(model);
        }
    }

    private JarvisReactor reactor;
    private Intent pendingAction;
    private void approveAction(Intent action, String description) {
        continuousMode = false;
        new android.app.AlertDialog.Builder(this).setTitle("Confirm JARVIS action").setMessage(description)
            .setNegativeButton("Cancel", null).setPositiveButton("Continue", (d,w) -> {
                android.app.KeyguardManager km = getSystemService(android.app.KeyguardManager.class);
                Intent auth = km.createConfirmDeviceCredentialIntent("JARVIS Guardian", description);
                if (auth == null) { status.setText("Set a secure screen lock first."); return; }
                pendingAction = action;
                startActivityForResult(auth, 402);
            }).show();
    }

    private void setBusy(boolean value) {
        if (reactor != null)
            reactor.setState(value ? "thinking" : "standby");
        busy = value;
        activate.setEnabled(!value);
        importModel.setEnabled(!value);
    }

    private void speak(String text) {
        speakNormalized(text.replaceAll(
            "(?i)J[. -]*A[. -]*R[. -]*V[. -]*I[. -]*S[.]?",
            "Jarvis"));
    }

    private void speakNormalized(String text) {
        if (reactor != null)
            reactor.setState("speaking");
        if (isDestroyed()) return;

        neuralVoice.speak(text, () -> {
            if (reactor != null)
                reactor.setState("standby");
            if (continuousMode && !busy
                && !isFinishing() && !isDestroyed()
                && hasWindowFocus()) {
                startListening();
            }
        }, () -> {
            if (isDestroyed()) return;

            if (ready && voice != null) {
                voice.speak(text,
                    TextToSpeech.QUEUE_FLUSH,
                    null, "jarvis_reply");
            }
        });
    }

    private void loadModel(File file) {
        setBusy(true);
        status.setText("LOADING AI ENGINE...");

        worker.execute(() -> {
            try {
                modelReady = ai.loadModel(file.getAbsolutePath());

                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    setBusy(false);

                    if (modelReady) {
                        status.setText("SYSTEM ONLINE - AI READY");
                        speak("All systems are operational.");
                    } else {
                        status.setText("MODEL LOADING FAILED");
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    setBusy(false);
                    status.setText("ERROR: " + e.getMessage());
                });
            }
        });
    }

    private void startListening() {
        if (listening || busy || isDestroyed() || !continuousMode || !hasWindowFocus()) return;

        if (neuralVoice != null) neuralVoice.stop();
        if (voice != null) voice.stop();

        if (useWhisper && hearing.available()) {
            listening = true;
            status.setText("LISTENING - WHISPER");
            reactor.setState("listening");
            hearing.start(text -> {
                listening = false;
                if (!continuousMode || isDestroyed()) return;
                if (text.isEmpty()) {
                    if (++micRetries <= 3 && hasWindowFocus()) {
                        status.setText("No speech detected - listening again...");
                        new android.os.Handler(getMainLooper()).postDelayed(() -> {
                            if (continuousMode && hasWindowFocus()) startListening();
                        }, 350);
                    } else {
                        continuousMode = false;
                        reactor.setState("standby");
                        status.setText("No speech detected. Press Activate Jarvis to retry.");
                    }
                    return;
                }
                ArrayList<String> results = new ArrayList<>();
                micRetries = 0;
                results.add(text);
                Intent data = new Intent();
                data.putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, results);
                onActivityResult(200, RESULT_OK, data);
            });
            return;
        }
        try {
            if (recognizer == null) {
                if (android.os.Build.VERSION.SDK_INT >= 31
                    && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                    recognizer = SpeechRecognizer
                        .createOnDeviceSpeechRecognizer(this);
                } else {
                    status.setText("Offline speech recognition unavailable");
                    continuousMode = false;
                    if (reactor != null) reactor.setState("standby");
                    return;
                }

                recognizer.setRecognitionListener(
                    new RecognitionListener() {
                        public void onReadyForSpeech(Bundle b) {
            if (reactor != null) reactor.setState("listening");
                            status.setText("LISTENING...");
                        }

                        public void onBeginningOfSpeech() {}
                        public void onRmsChanged(float rms) {}
                        public void onBufferReceived(byte[] b) {}

                        public void onEndOfSpeech() {
                            status.setText("PROCESSING VOICE...");
                        }

                        public void onError(int error) {
                            listening = false;
                            if (continuousMode && micRetries++ < 3 &&
                                (error == SpeechRecognizer.ERROR_NO_MATCH ||
                                 error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                                 error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY)) {
                                new android.os.Handler(getMainLooper()).postDelayed(() -> {
                                    if (continuousMode && hasWindowFocus()) startListening();
                                }, 700);
                                return;
                            }
                            continuousMode = false;
                            if (reactor != null) reactor.setState("standby");
                            status.setText("STANDBY - MIC ERROR " + error);
                        }

                        public void onResults(Bundle b) {
                            listening = false;
                            micRetries = 0;
                            if (!continuousMode) return;

                            ArrayList<String> results =
                                b.getStringArrayList(
                                    SpeechRecognizer.RESULTS_RECOGNITION);

                            if (results == null || results.isEmpty()) {
                                continuousMode = false;
                                if (reactor != null) reactor.setState("standby");
                                status.setText("STANDBY");
                                return;
                            }

                            Intent data = new Intent();
                            data.putStringArrayListExtra(
                                RecognizerIntent.EXTRA_RESULTS, results);

                            onActivityResult(200, RESULT_OK, data);
                        }

                        public void onPartialResults(Bundle b) {
                            ArrayList<String> partial = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                            if (listening && partial != null && !partial.isEmpty()) status.setText(partial.get(0));
                        }
                        public void onEvent(int type, Bundle b) {}
                    });
            }

            Intent intent = new Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH);

            intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);

            intent.putExtra(
                RecognizerIntent.EXTRA_LANGUAGE, "en-US");
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);

            listening = true;
            status.setText("ACTIVATING MICROPHONE...");
            recognizer.startListening(intent);

        } catch (Exception e) {
            listening = false;
            continuousMode = false;
            if (reactor != null) reactor.setState("standby");
            status.setText("MIC ERROR: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int requestCode,
        int resultCode, Intent data) {

        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 402) { if (resultCode == RESULT_OK && pendingAction != null) { try { startActivity(pendingAction); } catch (Exception e) { status.setText("Action unavailable"); } } pendingAction = null; return; }
        if (requestCode == 401) { status.setText(resultCode == RESULT_OK ? "Device credential verified" : "Verification cancelled"); return; }

        if (resultCode != RESULT_OK || data == null) {
            continuousMode = false;
            if (reactor != null) reactor.setState("standby");
            return;
        }

        if (requestCode == 300) {

            setBusy(true);
            modelReady = false;
            status.setText("IMPORTING AI MODEL...");

            worker.execute(() -> {
                File temp = new File(getFilesDir(), "import.gguf");
                File file = new File(getFilesDir(), "jarvis.gguf");

                try {
                    ai.releaseModel();

                    try (InputStream in =
                            getContentResolver().openInputStream(data.getData());
                         OutputStream out =
                            new FileOutputStream(temp)) {

                        if (in == null)
                            throw new IOException("Cannot open model");

                        byte[] buffer = new byte[65536];
                        int length;

                        while ((length = in.read(buffer)) != -1) {
                            out.write(buffer, 0, length);
                        }
                    }

                    if (!temp.renameTo(file))
                        throw new IOException("Cannot save model");

                    runOnUiThread(() -> {
                        if (!isDestroyed()) loadModel(file);
                    });

                } catch (Exception e) {
                    temp.delete();
                    runOnUiThread(() -> {
                        if (isDestroyed()) return;
                        setBusy(false);
                        status.setText("IMPORT FAILED: " + e.getMessage());
                    });
                }
            });

        } else if (requestCode == 200) {

            ArrayList<String> results =
                data.getStringArrayListExtra(
                    RecognizerIntent.EXTRA_RESULTS);

            if (results == null || results.isEmpty()) return;


            String command = results.get(0).replaceAll("(?i)\\b(leonel|lionel|lion el)\\s+(messi|messy|mesi)\\b", "Lionel Messi").trim()
                .replaceFirst("(?i)^jarvis[ ,]+", "");

            lastSources = "";

            String normalized = command.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9 ]", "").trim();

            String controlReply = null;
            java.util.regex.Matcher call = java.util.regex.Pattern.compile("(?i)^call\\s+([+0-9][0-9 ()-]{6,20})[.!?]*$").matcher(command);
            if (call.matches()) {
                String number = call.group(1).replaceAll("[ ()-]", "");
                approveAction(new Intent(Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", number, null)), "Call " + number);
                return;
            }
            java.util.regex.Matcher msg = java.util.regex.Pattern.compile("(?i)^text\\s+([+0-9][0-9 ()-]{6,20})\\s+(?:saying|that)\\s+(.+)$").matcher(command);
            if (msg.matches()) {
                String number = msg.group(1).replaceAll("[ ()-]", "");
                Intent send = new Intent(Intent.ACTION_SENDTO, android.net.Uri.fromParts("smsto", number, null));
                send.putExtra("sms_body", msg.group(2));
                approveAction(send, "Text " + number + ": " + msg.group(2));
                return;
            }

            android.content.SharedPreferences personalMemory =
                getSharedPreferences("jarvis_personal_memory", MODE_PRIVATE);

            String lowerCommand = command.toLowerCase(Locale.ROOT);

            if (lowerCommand.startsWith("remember that ")) {
                String fact = command.substring(14).trim();
                if (!fact.isEmpty()) {
                    String saved = personalMemory.getString("facts", "");

                    if (fact.length() > 500) {
                        speak("Please give me a shorter fact, sir.");
                        return;
                    }

                    if (java.util.Arrays.asList(saved.split("\\n")).contains(fact)) {
                        speak("I already remember that, sir.");
                        return;
                    }
                    personalMemory.edit().putString(
                        "facts", recentText(saved + "\n" + fact, 12000)).apply();

                    status.setText("Memory saved.");
                    speak("Certainly, sir. I will remember that.");
                    return;
                }
            }

            if (lowerCommand.equals("what do you remember about me")) {
                String facts = personalMemory.getString("facts", "").trim();
                String answer = facts.isEmpty()
                    ? "I have no saved personal memories yet, sir."
                    : "Here is what I remember. " + facts;

                status.setText(answer);

                speak(answer);
                return;
            }

            if (lowerCommand.equals("forget all personal memories")) {
                personalMemory.edit().clear().apply();
                getSharedPreferences("jarvis_memory", MODE_PRIVATE)
                    .edit().clear().apply();
                conversation = "";
                status.setText("Personal memories cleared.");
                speak("Your saved personal memories have been cleared, sir.");
                return;
            }


            if (normalized.matches(
                "(jarvis )?(what is your name|whats your name|who are you)")) {
                controlReply = "I am Jarvis, your personal AI assistant, sir.";
            } else if (normalized.matches(
                "(jarvis )?(who created you|who made you|who designed you|who is your creator)")) {
                controlReply = "I was configured by the owner of this device, sir.";
            } else if (normalized.contains("battery percentage")
                || normalized.contains("battery level")) {

                android.os.BatteryManager bm =
                    (android.os.BatteryManager)
                    getSystemService(BATTERY_SERVICE);

                int level = bm.getIntProperty(
                    android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);

                controlReply = level >= 0 && level <= 100
                    ? "Your battery is at " + level + " percent, sir."
                    : "Battery information is unavailable, sir.";
            } else if (normalized.equals("open settings")
                || normalized.equals("jarvis open settings")) {

                continuousMode = false;

                if (reactor != null) reactor.setState("standby");
                startActivity(new Intent(
                    android.provider.Settings.ACTION_SETTINGS));
                controlReply = "Opening settings, sir.";
            }


            if (normalized.matches("(jarvis )?(what time is it|tell me the time|current time)")) {
                controlReply = "It is " + new java.text.SimpleDateFormat(
                    "h:mm a", Locale.UK).format(new java.util.Date()) + ", sir.";
            }

            if (normalized.matches("(jarvis )?(what is todays date|what is the date|todays date)")) {
                controlReply = "Today is " + new java.text.SimpleDateFormat(
                    "EEEE, d MMMM yyyy", Locale.UK).format(new java.util.Date()) + ", sir.";
            }

            if (normalized.matches("(jarvis )?open camera")) {
                try {
                    startActivity(new Intent(
                        android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
                    continuousMode = false;
                    if (reactor != null) reactor.setState("standby");
                    controlReply = "Opening camera, sir.";
                } catch (Exception e) {
                    controlReply = "Camera is unavailable, sir.";
                }
            }

            if (normalized.matches("(jarvis )?open calculator")) {
                try {
                    Intent calculator = Intent.makeMainSelectorActivity(
                        Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR);
                    startActivity(calculator);
                    continuousMode = false;
                    if (reactor != null) reactor.setState("standby");
                    controlReply = "Opening calculator, sir.";
                } catch (Exception e) {
                    controlReply = "Calculator is unavailable, sir.";
                }
            }


            String targetPackage = null;

            if (normalized.matches("(jarvis )?open youtube"))
                targetPackage = "com.google.android.youtube";

            if (normalized.matches("(jarvis )?open chrome"))
                targetPackage = "com.android.chrome";

            if (normalized.matches("(jarvis )?open (google )?maps"))
                targetPackage = "com.google.android.apps.maps";

            if (targetPackage != null) {
                Intent launch = getPackageManager()
                    .getLaunchIntentForPackage(targetPackage);

                if (launch != null) {
                    continuousMode = false;
                    startActivity(launch);
                    controlReply = "Opening the application, sir.";
                } else {
                    controlReply = "The application is unavailable, sir.";
                }
            }

            if (normalized.matches("(jarvis )?open wifi settings")) {
                continuousMode = false;
                startActivity(new Intent(
                    android.provider.Settings.ACTION_WIFI_SETTINGS));
                controlReply = "Opening Wi-Fi settings, sir.";
            }

            if (controlReply != null) {
                status.setText(controlReply);
                speak(controlReply);
                return;
            }


            android.content.SharedPreferences memory =
                getSharedPreferences("jarvis_memory", MODE_PRIVATE);

            String lower = command.toLowerCase(Locale.ROOT)
                .replace("favorite", "favourite")
                .replace("footballer", "football player");

            String key = "favourite_player";
            String marker = "my favourite football player is ";

            if (lower.contains(marker)) {
                String value = lower.substring(
                    lower.indexOf(marker) + marker.length())
                    .replaceAll("[.!?]+$", "").trim();

                if (!value.isEmpty()) {
                    memory.edit().putString(key, value).apply();

                    String reply = "Certainly, sir. I will remember that your favourite football player is " + value + ".";
                    status.setText(reply);
                    speak(reply);
                    return;
                }
            }

            if (lower.contains("who is my favourite football player") ||
                lower.contains("who's my favourite football player")) {

                String value = memory.getString(key, "");

                String reply = value.isEmpty()
                    ? "You haven't told me yet, sir."
                    : "Your favourite football player is " + value + ", sir.";

                status.setText(reply);
                speak(reply);
                return;
            }

            if (lower.contains("forget my favourite football player")) {
                memory.edit().remove(key).apply();
                conversation = "";
                status.setText("Memory cleared.");
                speak("Memory cleared, sir.");
                return;
            }

            if (normalized.matches("(jarvis )?(stop|stop listening)")) {
                continuousMode = false;
                if (reactor != null) reactor.setState("standby");
                if (neuralVoice != null) neuralVoice.stop();
        if (voice != null) voice.stop();
                status.setText("STANDBY");
                return;
            }

            setBusy(true);
            status.setText("THINKING...\n" + command);

            final int currentId = ++responseId;
            final String[] sourceDetails = {""};

            worker.execute(() -> {
                String result;

                try {
                    String query = command.trim();

                    if (LiveKnowledge.needsLive(query)) {
                        LiveKnowledge.Result live =
                            LiveKnowledge.search(
                                MainActivity.this, ai, query);

                        result = live.answer;
                        sourceDetails[0] = live.sources;
                    } else {
                        result = ai.generate(
                            "Current date: " + new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date()) + "\nSaved personal facts:\n"
                            + recentText(personalMemory.getString("facts", ""), 1200)
                            + "\nPrevious conversation:\n"
                            + conversation
                            + "\nCurrent question: " + command);
                    }

                    conversation += "\nUser: " + command
                        + "\nJARVIS: " + result;

                    if (conversation.length() > 1600) {
                        conversation = conversation.substring(
                            conversation.length() - 1600);
                    }
                } catch (Exception e) {
                    result = "AI processing failed.";
                }

                final String answer = result;

                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    setBusy(false);

                    if (currentId == responseId) {
                        lastSources = sourceDetails[0];
                        status.setText(answer);
                        speak(answer);
                    }
                });
            });
        }
    }

    private static String recentText(String value, int limit) {
        return value.length() <= limit ? value :
            value.substring(value.length() - limit);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (hearing != null) hearing.stop();
        continuousMode = false;
        listening = false;
        responseId++;
        if (recognizer != null) recognizer.cancel();
        if (neuralVoice != null) neuralVoice.stop();
        if (voice != null) voice.stop();
        if (reactor != null) reactor.setState("standby");
    }

    @Override
    protected void onDestroy() {
        if (hearing != null) hearing.shutdown();
        if (neuralVoice != null) neuralVoice.shutdown();
        if (recognizer != null) {
            recognizer.cancel();
            recognizer.destroy();
            recognizer = null;
        }
        responseId++;

        if (voice != null) {
            voice.stop();
            voice.shutdown();
        }

        worker.execute(() -> {
            if (ai != null) ai.releaseModel();
        });

        worker.shutdown();
        super.onDestroy();
    }
}
