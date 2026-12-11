package com.jarvis.assistant;

public class LocalAI {

    static {
        System.loadLibrary("ggml-base");
        System.loadLibrary("ggml-cpu");
        System.loadLibrary("ggml");
        System.loadLibrary("llama");
        System.loadLibrary("jarvis_ai");
    }

    public native boolean loadModel(String path);

    public native String generate(String prompt);

    public native void releaseModel();
}
