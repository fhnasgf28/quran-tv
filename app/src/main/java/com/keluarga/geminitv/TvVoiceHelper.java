package com.keluarga.geminitv;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;

/**
 * Lifecycle-safe wrapper around Android TV SpeechRecognizer (id-ID)
 * with live partial transcripts and RMS amplitude updates for the waveform equalizer.
 */
public final class TvVoiceHelper {

    public interface Listener {
        void onReadyForSpeech();
        void onRmsChanged(float rmsdB);
        void onPartialTranscript(String text);
        void onFinalTranscript(String text);
        void onVoiceError(int errorCode, String friendlyMessage);
    }

    private final Context appContext;
    private final Listener listener;
    private SpeechRecognizer recognizer;
    private boolean listening = false;
    private String lastPartial = "";

    public TvVoiceHelper(Context context, Listener listener) {
        this.appContext = context.getApplicationContext();
        this.listener = listener;
    }

    public boolean isAvailable() {
        return SpeechRecognizer.isRecognitionAvailable(appContext);
    }

    public boolean isListening() {
        return listening;
    }

    public String getLastPartial() {
        return lastPartial;
    }

    public void startListening() {
        stopListening();
        lastPartial = "";

        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            listener.onVoiceError(-1, "Layanan pengenalan suara belum aktif di TV. Gunakan tombol Ketik.");
            return;
        }

        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(appContext);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    listening = true;
                    listener.onReadyForSpeech();
                }

                @Override
                public void onBeginningOfSpeech() {}

                @Override
                public void onRmsChanged(float rmsdB) {
                    listener.onRmsChanged(rmsdB);
                }

                @Override
                public void onBufferReceived(byte[] buffer) {}

                @Override
                public void onEndOfSpeech() {
                    listening = false;
                }

                @Override
                public void onError(int error) {
                    listening = false;
                    // If user already spoke clear partial words before timeout/no-match, accept them.
                    if ((error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                            || error == SpeechRecognizer.ERROR_NO_MATCH)
                            && !lastPartial.trim().isEmpty()) {
                        String recovered = lastPartial.trim();
                        lastPartial = "";
                        listener.onFinalTranscript(recovered);
                        return;
                    }
                    listener.onVoiceError(error, mapError(error));
                }

                @Override
                public void onResults(Bundle results) {
                    listening = false;
                    String text = extractTopMatch(results);
                    if (text.isEmpty() && !lastPartial.trim().isEmpty()) {
                        text = lastPartial.trim();
                    }
                    lastPartial = "";
                    if (text.isEmpty()) {
                        listener.onVoiceError(
                                SpeechRecognizer.ERROR_NO_MATCH,
                                "Suara belum terdengar jelas. Tekan OK lalu bicara dekat mic remote.");
                    } else {
                        listener.onFinalTranscript(text);
                    }
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    String partial = extractTopMatch(partialResults);
                    if (!partial.isEmpty()) {
                        lastPartial = partial;
                        listener.onPartialTranscript(partial);
                    }
                }

                @Override
                public void onEvent(int eventType, Bundle params) {}
            });

            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID");
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "id-ID");
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L);
            listening = true;
            recognizer.startListening(intent);
        } catch (Exception e) {
            listening = false;
            listener.onVoiceError(-2, "Mic remote belum bisa diakses. Coba ulangi atau gunakan Ketik.");
        }
    }

    public void finishAndSubmit() {
        if (recognizer != null && listening) {
            try {
                recognizer.stopListening();
            } catch (Exception ignored) {
                // ignore
            }
        }
    }

    public void stopListening() {
        listening = false;
        if (recognizer != null) {
            try {
                recognizer.cancel();
                recognizer.destroy();
            } catch (Exception ignored) {
                // ignore
            }
            recognizer = null;
        }
    }

    public void destroy() {
        stopListening();
    }

    private static String extractTopMatch(Bundle bundle) {
        if (bundle == null) {
            return "";
        }
        ArrayList<String> list = bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (list != null && !list.isEmpty() && list.get(0) != null) {
            return list.get(0).trim();
        }
        return "";
    }

    private static String mapError(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_AUDIO:
                return "Audio mic remote bermasalah. Pastikan remote Bluetooth terhubung.";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "Izin mikrofon belum aktif. Izinkan akses mikrofon agar bisa bicara.";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "Koneksi internet dibutuhkan untuk mengenali suara.";
            case SpeechRecognizer.ERROR_NO_MATCH:
                return "Suara belum terdengar jelas. Coba tekan OK lalu bicara lagi.";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "Belum ada suara masuk. Bicara dekat ke lubang mic di bagian atas remote.";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "Mic sedang sibuk. Tunggu sebentar lalu coba lagi.";
            default:
                return "Mic remote belum merespons (kode " + error + "). Coba lagi atau pakai Ketik.";
        }
    }
}
