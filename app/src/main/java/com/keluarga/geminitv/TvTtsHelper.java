package com.keluarga.geminitv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

/**
 * Indonesian Text-to-Speech helper using Google Speech Recognition & Synthesis (com.google.android.tts).
 * Always shuts down cleanly on Activity destroy so 0 MB stays in RAM.
 */
public final class TvTtsHelper {

    public interface Listener {
        void onSpeakingStateChanged(boolean speaking);
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private TextToSpeech tts;
    private boolean ready = false;
    private float speechRate = 1.0f;
    private String pendingSpeak = null;

    public TvTtsHelper(Context context, float initialRate, Listener listener) {
        this.speechRate = initialRate;
        this.listener = listener;
        this.tts = new TextToSpeech(context.getApplicationContext(), status -> {
            if (status == TextToSpeech.SUCCESS && tts != null) {
                Locale id = new Locale("id", "ID");
                int langRes = tts.setLanguage(id);
                if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.getDefault());
                }
                tts.setSpeechRate(speechRate);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                        notifyState(true);
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        notifyState(false);
                    }

                    @Override
                    public void onError(String utteranceId) {
                        notifyState(false);
                    }
                });
                ready = true;
                if (pendingSpeak != null) {
                    String toSay = pendingSpeak;
                    pendingSpeak = null;
                    speak(toSay);
                }
            }
        });
    }

    public void setSpeechRate(float rate) {
        this.speechRate = rate;
        if (ready && tts != null) {
            tts.setSpeechRate(rate);
        }
    }

    public void speak(String rawText) {
        String clean = GeminiProtocol.cleanForTts(rawText);
        if (clean.isEmpty()) {
            return;
        }
        if (!ready || tts == null) {
            pendingSpeak = clean;
            return;
        }
        tts.setSpeechRate(speechRate);
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "gemini_tv_utt");
    }

    public void stop() {
        pendingSpeak = null;
        if (tts != null) {
            try {
                tts.stop();
            } catch (Exception ignored) {
                // ignore
            }
        }
        notifyState(false);
    }

    public void shutdown() {
        stop();
        ready = false;
        if (tts != null) {
            try {
                tts.shutdown();
            } catch (Exception ignored) {
                // ignore
            }
            tts = null;
        }
    }

    private void notifyState(boolean speaking) {
        if (listener != null) {
            mainHandler.post(() -> listener.onSpeakingStateChanged(speaking));
        }
    }
}
