# Diagnostic-only entry points used by the separately compiled voice test APK.
# This preserves the called surface, not all application classes or minification globally.
-keep class com.saldovault.app.speech.DiaryRecognizer {
    public <init>(android.content.Context);
    public byte[] transcribe(float[], int);
    public void cancel();
    public void close();
}
-keep class com.saldovault.app.speech.BundledSpeech {
    public static final com.saldovault.app.speech.BundledSpeech INSTANCE;
    public long open(android.content.Context);
}
# WhisperNative and all members are already kept in proguard-rules.pro.
