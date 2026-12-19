package com.keluarga.geminitv;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.keluarga.geminitv.ui.GeminiShimmerBar;
import com.keluarga.geminitv.ui.GeminiSparkleView;
import com.keluarga.geminitv.ui.GeminiTheme;
import com.keluarga.geminitv.ui.VoiceWaveView;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Translucent bottom floating overlay triggered via the Xiaomi TV+ remote shortcut button.
 * Implements FigCraft Screen 02 (Overlay Listening) and Screen 03 (Overlay Gemini Answer).
 * Finishes completely on Back/Close so 0 MB remains in RAM while watching TV.
 */
public final class OverlayVoiceActivity extends Activity {

    private static final int REQ_RECORD_AUDIO = 202;

    private AppPrefs prefs;
    private ChatHistoryStore historyStore;
    private GeminiHttpClient httpClient;
    private TvVoiceHelper voiceHelper;
    private TvTtsHelper ttsHelper;
    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private ChatHistoryStore.ChatThread savedThread = null;
    private String lastAnswerText = "";
    private boolean isThinking = false;
    private GeminiHttpClient.RequestHandle activeRequest = null;
    private boolean streamingShownInAnswerSheet = false;

    // Listening sheet (Screen 02)
    private LinearLayout listeningSheet;
    private GeminiSparkleView listenSparkle;
    private TextView listenStatusLabel;
    private TextView listenMetaRight;
    private VoiceWaveView listenWave;
    private TextView listenTranscript;
    private TextView btnListenDone;
    private GeminiShimmerBar listenBottomShimmer;

    // Answer sheet (Screen 03)
    private LinearLayout answerSheet;
    private GeminiShimmerBar answerTopShimmer;
    private TextView promptEchoText;
    private View ttsDot;
    private TextView ttsStatusText;
    private GeminiSparkleView answerSparkle;
    private TextView answerBodyText;
    private TextView answerFallbackNote;
    private TextView btnAskAgain;
    private TextView btnReplay;
    private TextView btnFullScreen;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new AppPrefs(this);
        prefs.tryImportKeyFromDropFile(this);
        historyStore = new ChatHistoryStore(new File(getFilesDir(), "gemini_history.json"));
        historyStore.autoCleanIfOversized();
        httpClient = new GeminiHttpClient();

        ttsHelper = new TvTtsHelper(this, prefs.getTtsRate(), speaking -> {
            if (ttsDot != null) {
                ttsDot.setBackground(GeminiTheme.roundedRect(this,
                        speaking ? GeminiTheme.ACCENT_MINT : GeminiTheme.INK_MUTED, 0, 4f));
            }
            if (ttsStatusText != null && savedThread != null) {
                String mName = GeminiModels.shortLabel(savedThread.lastModelId);
                ttsStatusText.setText((speaking ? "Membacakan" : "Selesai") + "  ·  " + mName);
                ttsStatusText.setTextColor(speaking ? GeminiTheme.ACCENT_MINT : GeminiTheme.INK_MUTED);
            }
        });

        voiceHelper = new TvVoiceHelper(this, new TvVoiceHelper.Listener() {
            @Override
            public void onReadyForSpeech() {
                listenStatusLabel.setText("Gemini mendengarkan");
                listenTranscript.setText("Silakan bicara ke mic remote...");
                listenTranscript.setTextColor(GeminiTheme.INK_MUTED);
            }

            @Override
            public void onRmsChanged(float rmsdB) {
                listenWave.updateRmsDb(rmsdB);
            }

            @Override
            public void onPartialTranscript(String text) {
                listenTranscript.setText(text + " |");
                listenTranscript.setTextColor(GeminiTheme.INK_PRIMARY);
            }

            @Override
            public void onFinalTranscript(String text) {
                listenWave.setActive(false);
                listenSparkle.setAnimating(true);
                handleSpokenPrompt(text);
            }

            @Override
            public void onVoiceError(int errorCode, String friendlyMessage) {
                listenWave.setActive(false);
                listenSparkle.setAnimating(false);
                listenBottomShimmer.setShimmering(false);
                listenStatusLabel.setText("Siap mendengarkan lagi");
                listenTranscript.setText(friendlyMessage);
                listenTranscript.setTextColor(GeminiTheme.INK_SOFT);
                btnListenDone.setText("Coba Lagi");
                btnListenDone.requestFocus();
            }
        });

        setContentView(buildOverlayRoot());
        startVoiceMode();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (ttsHelper != null) {
            ttsHelper.stop();
        }
        startVoiceMode();
    }

    @Override
    protected void onDestroy() {
        if (activeRequest != null) {
            activeRequest.cancel();
            activeRequest = null;
        }
        if (voiceHelper != null) {
            voiceHelper.destroy();
        }
        if (ttsHelper != null) {
            ttsHelper.shutdown();
        }
        networkExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (activeRequest != null) {
            activeRequest.cancel();
            activeRequest = null;
        }
        finish();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startVoiceCaptureNow();
            } else {
                listenStatusLabel.setText("Izin mikrofon diperlukan");
                listenTranscript.setText("Gunakan tombol Ketik atau izinkan mikrofon untuk bicara.");
            }
        }
    }

    private View buildOverlayRoot() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x00000000);
        int marginH = GeminiTheme.dp(this, 80);
        int marginBottom = GeminiTheme.dp(this, 32);

        listeningSheet = buildListeningSheet();
        FrameLayout.LayoutParams lLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lLp.leftMargin = marginH;
        lLp.rightMargin = marginH;
        lLp.bottomMargin = marginBottom;
        root.addView(listeningSheet, lLp);

        answerSheet = buildAnswerSheet();
        answerSheet.setVisibility(View.GONE);
        FrameLayout.LayoutParams aLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        aLp.leftMargin = marginH;
        aLp.rightMargin = marginH;
        aLp.bottomMargin = marginBottom;
        root.addView(answerSheet, aLp);

        return root;
    }

    private LinearLayout buildListeningSheet() {
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(GeminiTheme.roundedRect(
                this, GeminiTheme.BG_SURFACE, GeminiTheme.LINE_SUBTLE, 20f));
        sheet.setElevation(GeminiTheme.dp(this, 14));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(GeminiTheme.dp(this, 24), GeminiTheme.dp(this, 18),
                GeminiTheme.dp(this, 24), GeminiTheme.dp(this, 18));

        // Top meta row
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        listenSparkle = new GeminiSparkleView(this);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 16), GeminiTheme.dp(this, 16));
        spLp.rightMargin = GeminiTheme.dp(this, 10);
        topRow.addView(listenSparkle, spLp);

        listenStatusLabel = new TextView(this);
        listenStatusLabel.setText("Gemini mendengarkan");
        listenStatusLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        listenStatusLabel.setTypeface(GeminiTheme.sansMedium());
        listenStatusLabel.setTextColor(GeminiTheme.FOCUS_BLUE);
        topRow.addView(listenStatusLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        listenMetaRight = new TextView(this);
        listenMetaRight.setText("Mic remote aktif  ·  " + GeminiModels.shortLabel(prefs.getModelId()));
        listenMetaRight.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        listenMetaRight.setTypeface(GeminiTheme.monoRegular(this));
        listenMetaRight.setTextColor(GeminiTheme.INK_MUTED);
        topRow.addView(listenMetaRight);
        inner.addView(topRow);

        // Main transcript + wave + buttons row
        LinearLayout midRow = new LinearLayout(this);
        midRow.setOrientation(LinearLayout.HORIZONTAL);
        midRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mLp.topMargin = GeminiTheme.dp(this, 14);

        listenWave = new VoiceWaveView(this);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 32), GeminiTheme.dp(this, 26));
        wLp.rightMargin = GeminiTheme.dp(this, 14);
        midRow.addView(listenWave, wLp);

        listenTranscript = new TextView(this);
        listenTranscript.setText("Silakan bicara ke mic remote...");
        listenTranscript.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        listenTranscript.setTypeface(GeminiTheme.sansMedium());
        listenTranscript.setTextColor(GeminiTheme.INK_PRIMARY);
        listenTranscript.setMaxLines(2);
        listenTranscript.setEllipsize(TextUtils.TruncateAt.END);
        midRow.addView(listenTranscript, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnListenDone = GeminiTheme.createPillButton(this, "Selesai", true);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.leftMargin = GeminiTheme.dp(this, 14);
        btnListenDone.setOnClickListener(v -> {
            if (isThinking) {
                return;
            }
            if (voiceHelper.isListening()) {
                voiceHelper.finishAndSubmit();
            } else {
                startVoiceCaptureNow();
            }
        });
        midRow.addView(btnListenDone, dLp);

        TextView btnType = GeminiTheme.createPillButton(this, "Ketik", false);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.leftMargin = GeminiTheme.dp(this, 8);
        btnType.setOnClickListener(v -> {
            voiceHelper.stopListening();
            showOverlayTypeDialog();
        });
        midRow.addView(btnType, tLp);

        TextView btnCancel = GeminiTheme.createPillButton(this, "Batal", false);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.leftMargin = GeminiTheme.dp(this, 8);
        btnCancel.setOnClickListener(v -> {
            if (activeRequest != null) {
                activeRequest.cancel();
                activeRequest = null;
            }
            finish();
        });
        midRow.addView(btnCancel, cLp);

        inner.addView(midRow, mLp);
        sheet.addView(inner);

        listenBottomShimmer = new GeminiShimmerBar(this);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, GeminiTheme.dp(this, 3));
        shLp.leftMargin = GeminiTheme.dp(this, 18);
        shLp.rightMargin = GeminiTheme.dp(this, 18);
        sheet.addView(listenBottomShimmer, shLp);

        return sheet;
    }

    private LinearLayout buildAnswerSheet() {
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(GeminiTheme.roundedRect(
                this, GeminiTheme.BG_SURFACE, GeminiTheme.LINE_SUBTLE, 20f));
        sheet.setElevation(GeminiTheme.dp(this, 14));

        answerTopShimmer = new GeminiShimmerBar(this);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, GeminiTheme.dp(this, 2));
        shLp.leftMargin = GeminiTheme.dp(this, 18);
        shLp.rightMargin = GeminiTheme.dp(this, 18);
        sheet.addView(answerTopShimmer, shLp);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(GeminiTheme.dp(this, 24), GeminiTheme.dp(this, 16),
                GeminiTheme.dp(this, 24), GeminiTheme.dp(this, 18));

        // Top echo + TTS status row
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        promptEchoText = new TextView(this);
        promptEchoText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        promptEchoText.setTypeface(GeminiTheme.sansRegular());
        promptEchoText.setTextColor(GeminiTheme.INK_SOFT);
        promptEchoText.setSingleLine(true);
        promptEchoText.setEllipsize(TextUtils.TruncateAt.END);
        promptEchoText.setPadding(GeminiTheme.dp(this, 14), GeminiTheme.dp(this, 6),
                GeminiTheme.dp(this, 14), GeminiTheme.dp(this, 6));
        promptEchoText.setBackground(GeminiTheme.roundedRect(this, GeminiTheme.BG_SURFACE_HIGH, 0, 16f));
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        eLp.rightMargin = GeminiTheme.dp(this, 16);
        topRow.addView(promptEchoText, eLp);

        ttsDot = new View(this);
        ttsDot.setBackground(GeminiTheme.roundedRect(this, GeminiTheme.ACCENT_MINT, 0, 4f));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 6), GeminiTheme.dp(this, 6));
        dotLp.rightMargin = GeminiTheme.dp(this, 8);
        topRow.addView(ttsDot, dotLp);

        ttsStatusText = new TextView(this);
        ttsStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        ttsStatusText.setTypeface(GeminiTheme.monoRegular(this));
        ttsStatusText.setTextColor(GeminiTheme.ACCENT_MINT);
        topRow.addView(ttsStatusText);
        inner.addView(topRow);

        // Divider
        View div1 = new View(this);
        div1.setBackgroundColor(GeminiTheme.LINE_DIVIDER);
        LinearLayout.LayoutParams d1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, GeminiTheme.dp(this, 1)));
        d1Lp.topMargin = GeminiTheme.dp(this, 12);
        d1Lp.bottomMargin = GeminiTheme.dp(this, 14);
        inner.addView(div1, d1Lp);

        // Answer body row (scrollable up to 170dp height)
        LinearLayout ansRow = new LinearLayout(this);
        ansRow.setOrientation(LinearLayout.HORIZONTAL);
        ansRow.setGravity(Gravity.TOP);

        answerSparkle = new GeminiSparkleView(this);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 18), GeminiTheme.dp(this, 18));
        spLp.topMargin = GeminiTheme.dp(this, 3);
        spLp.rightMargin = GeminiTheme.dp(this, 14);
        ansRow.addView(answerSparkle, spLp);

        ScrollView ansScroll = new ScrollView(this);
        ansScroll.setVerticalScrollBarEnabled(true);
        ansScroll.setFocusable(true);
        LinearLayout ansCol = new LinearLayout(this);
        ansCol.setOrientation(LinearLayout.VERTICAL);

        answerBodyText = new TextView(this);
        answerBodyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        answerBodyText.setTypeface(GeminiTheme.sansRegular());
        answerBodyText.setTextColor(GeminiTheme.INK_PRIMARY);
        answerBodyText.setLineSpacing(GeminiTheme.dp(this, 4), 1.0f);
        ansCol.addView(answerBodyText);

        answerFallbackNote = new TextView(this);
        answerFallbackNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        answerFallbackNote.setTypeface(GeminiTheme.monoRegular(this));
        answerFallbackNote.setTextColor(GeminiTheme.ACCENT_MINT);
        answerFallbackNote.setVisibility(View.GONE);
        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fbLp.topMargin = GeminiTheme.dp(this, 6);
        ansCol.addView(answerFallbackNote, fbLp);

        ansScroll.addView(ansCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                0, GeminiTheme.dp(this, 176), 1f);
        ansRow.addView(ansScroll, scLp);
        inner.addView(ansRow);

        // Divider 2
        View div2 = new View(this);
        div2.setBackgroundColor(GeminiTheme.LINE_DIVIDER);
        LinearLayout.LayoutParams d2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, GeminiTheme.dp(this, 1)));
        d2Lp.topMargin = GeminiTheme.dp(this, 12);
        d2Lp.bottomMargin = GeminiTheme.dp(this, 14);
        inner.addView(div2, d2Lp);

        // Bottom actions + hint row
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);

        btnAskAgain = GeminiTheme.createPillButton(this, "Tanya Lagi", true);
        btnAskAgain.setOnClickListener(v -> {
            if (ttsHelper != null) {
                ttsHelper.stop();
            }
            startVoiceMode();
        });
        btnRow.addView(btnAskAgain);

        btnReplay = GeminiTheme.createPillButton(this, "Ulangi Suara", false);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.leftMargin = GeminiTheme.dp(this, 8);
        btnReplay.setOnClickListener(v -> {
            if (ttsHelper != null && !lastAnswerText.isEmpty()) {
                ttsHelper.speak(lastAnswerText);
            }
        });
        btnRow.addView(btnReplay, rLp);

        btnFullScreen = GeminiTheme.createPillButton(this, "Layar Penuh", false);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.leftMargin = GeminiTheme.dp(this, 8);
        btnFullScreen.setOnClickListener(v -> {
            if (ttsHelper != null) {
                ttsHelper.stop();
            }
            Intent main = new Intent(this, MainActivity.class);
            if (savedThread != null) {
                main.putExtra(MainActivity.EXTRA_THREAD_ID, savedThread.id);
            }
            main.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(main);
            finish();
        });
        btnRow.addView(btnFullScreen, fLp);

        TextView btnClose = GeminiTheme.createPillButton(this, "Tutup", false);
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clLp.leftMargin = GeminiTheme.dp(this, 8);
        btnClose.setOnClickListener(v -> {
            if (activeRequest != null) {
                activeRequest.cancel();
                activeRequest = null;
            }
            finish();
        });
        btnRow.addView(btnClose, clLp);

        btnRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        TextView hint = new TextView(this);
        hint.setText("OK Tanya Lagi  ·  ◀▶ Pilih  ·  Kembali Lanjut Nonton");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        hint.setTypeface(GeminiTheme.sansRegular());
        hint.setTextColor(GeminiTheme.INK_MUTED);
        btnRow.addView(hint);

        inner.addView(btnRow);
        sheet.addView(inner);
        return sheet;
    }

    private void startVoiceMode() {
        isThinking = false;
        listeningSheet.setVisibility(View.VISIBLE);
        answerSheet.setVisibility(View.GONE);
        listenMetaRight.setText("Mic remote aktif  ·  " + GeminiModels.shortLabel(prefs.getModelId()));
        btnListenDone.setText("Selesai");
        btnListenDone.requestFocus();

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, REQ_RECORD_AUDIO);
            return;
        }
        startVoiceCaptureNow();
    }

    private void startVoiceCaptureNow() {
        listenSparkle.setAnimating(true);
        listenWave.setActive(true);
        listenBottomShimmer.setShimmering(true);
        listenStatusLabel.setText("Gemini mendengarkan");
        listenTranscript.setText("Silakan bicara ke mic remote...");
        listenTranscript.setTextColor(GeminiTheme.INK_MUTED);
        btnListenDone.setText("Selesai");
        voiceHelper.startListening();
    }

    private void showOverlayTypeDialog() {
        EditText input = new EditText(this);
        input.setHint("Tulis pertanyaan untuk Gemini...");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setTextColor(GeminiTheme.INK_PRIMARY);
        input.setHintTextColor(GeminiTheme.INK_MUTED);

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Tanya Gemini")
                .setView(input)
                .setPositiveButton("Kirim", (d, w) -> {
                    String text = input.getText().toString().trim();
                    if (!text.isEmpty()) {
                        handleSpokenPrompt(text);
                    }
                })
                .setNegativeButton("Batal", (d, w) -> finish())
                .show();
    }

    private void handleSpokenPrompt(String prompt) {
        String cleanPrompt = prompt.trim();
        if (cleanPrompt.isEmpty()) {
            return;
        }

        // 1. Instant local TV action check
        if (prefs.isLocalActionsEnabled()) {
            LocalTvActions.Action local = LocalTvActions.detect(cleanPrompt);
            if (local != null) {
                String res = LocalTvActions.execute(this, local);
                Toast.makeText(this, res, Toast.LENGTH_SHORT).show();
                if (prefs.isTtsEnabled() && ttsHelper != null) {
                    ttsHelper.speak(res);
                }
                finish();
                return;
            }
        }

        // 2. Key & local quota checks
        final String modelId = prefs.getModelId();
        if (!prefs.hasActiveKeyForModel(modelId) && !prefs.hasAnyApiKey()) {
            showAnswerState(cleanPrompt,
                    "Kunci API belum diatur. Buka Gemini TV lalu masuk ke Pengaturan.",
                    modelId, false, "");
            return;
        }
        if (prefs.isDailyLimitReached()) {
            showAnswerState(cleanPrompt,
                    "Batas harian lokal (" + prefs.getDailyLimit()
                            + " pertanyaan) sudah tercapai hari ini. Ubah di Pengaturan jika perlu.",
                    modelId, false, "");
            return;
        }

        // 3. Thinking & streaming state
        if (activeRequest != null) {
            activeRequest.cancel();
        }
        final GeminiHttpClient.RequestHandle handle = new GeminiHttpClient.RequestHandle();
        activeRequest = handle;
        streamingShownInAnswerSheet = false;
        isThinking = true;
        listenStatusLabel.setText(GeminiModels.shortLabel(modelId) + " sedang menjawab...");
        listenTranscript.setText(cleanPrompt);
        listenTranscript.setTextColor(GeminiTheme.INK_PRIMARY);
        listenSparkle.setAnimating(true);
        listenBottomShimmer.setShimmering(true);

        final GeminiHttpClient.Credentials creds = new GeminiHttpClient.Credentials(
                prefs.getApiKey(), prefs.getHashmicroApiKey(), prefs.getHashmicroBaseUrl());
        final GeminiHttpClient.McpConfig mcpConfig = new GeminiHttpClient.McpConfig(
                prefs.isMcpEnabled(), prefs.getMcpUrl(), prefs.getMcpToken(), prefs.getMcpConfirmMode());
        final String style = prefs.getAnswerStyle();
        final boolean autoFallback = prefs.isAutoFallbackEnabled();
        final ChatHistoryStore.ChatThread prior = savedThread;

        final GeminiHttpClient.ProgressListener progress = new GeminiHttpClient.ProgressListener() {
            @Override
            public void onStatusUpdate(String statusMessage) {
                mainHandler.post(() -> {
                    if (handle != activeRequest || handle.isCancelled()) {
                        return;
                    }
                    listenStatusLabel.setText(statusMessage);
                    if (streamingShownInAnswerSheet && ttsStatusText != null) {
                        ttsStatusText.setText(statusMessage);
                        ttsStatusText.setTextColor(GeminiTheme.FOCUS_BLUE);
                    }
                });
            }

            @Override
            public void onStreamText(String partialDisplayText) {
                mainHandler.post(() -> {
                    if (handle != activeRequest || handle.isCancelled()
                            || partialDisplayText == null || partialDisplayText.isEmpty()) {
                        return;
                    }
                    if (!streamingShownInAnswerSheet) {
                        streamingShownInAnswerSheet = true;
                        listeningSheet.setVisibility(View.GONE);
                        answerSheet.setVisibility(View.VISIBLE);
                        promptEchoText.setText(cleanPrompt);
                        answerFallbackNote.setVisibility(View.GONE);
                        answerTopShimmer.setShimmering(true);
                        answerSparkle.setAnimating(true);
                        ttsStatusText.setText("Menulis  ·  " + GeminiModels.shortLabel(modelId));
                        ttsStatusText.setTextColor(GeminiTheme.FOCUS_BLUE);
                    }
                    answerBodyText.setText(partialDisplayText);
                });
            }
        };

        networkExecutor.execute(() -> {
            GeminiHttpClient.AskResult result = httpClient.ask(
                    creds, modelId, cleanPrompt, style, prior, autoFallback,
                    mcpConfig, this::confirmMcpToolOnUiThread, progress, handle);
            mainHandler.post(() -> {
                if (handle != activeRequest || handle.isCancelled() || result.cancelled) {
                    return;
                }
                activeRequest = null;
                isThinking = false;
                listenSparkle.setAnimating(false);
                listenBottomShimmer.setShimmering(false);
                answerTopShimmer.setShimmering(false);
                answerSparkle.setAnimating(false);

                if (result.ok) {
                    prefs.incrementDailyUsed();
                    savedThread = historyStore.recordTurn(
                            prior != null ? prior.id : null,
                            cleanPrompt,
                            result.displayText,
                            result.usedModelId,
                            result.interactionId,
                            result.fallbackUsed,
                            result.mcpToolsUsed,
                            prefs.getHistoryLimit(),
                            System.currentTimeMillis());
                    showAnswerState(cleanPrompt, result.displayText, result.usedModelId,
                            result.fallbackUsed, result.mcpToolsUsed);
                    if (prefs.isTtsEnabled() && ttsHelper != null) {
                        ttsHelper.speak(result.displayText);
                    }
                } else {
                    showAnswerState(cleanPrompt, result.errorMessage, result.usedModelId, false, "");
                }
            });
        });
    }

    private boolean confirmMcpToolOnUiThread(McpClient.ToolDef tool, org.json.JSONObject args) {
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicBoolean approved = new java.util.concurrent.atomic.AtomicBoolean(false);
        final String argSummary = (args != null && args.length() > 0) ? args.toString() : "(tanpa argumen)";
        mainHandler.post(() -> {
            if (isFinishing() || isDestroyed()) {
                latch.countDown();
                return;
            }
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Konfirmasi Tugas MCP Server")
                    .setMessage("Jalankan tool \"" + tool.name + "\" di server utama?\n\nParameter:\n" + argSummary)
                    .setCancelable(false)
                    .setPositiveButton("Jalankan (OK)", (d, w) -> {
                        approved.set(true);
                        latch.countDown();
                    })
                    .setNegativeButton("Batal", (d, w) -> {
                        approved.set(false);
                        latch.countDown();
                    })
                    .show();
        });
        try {
            latch.await(45L, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return approved.get();
    }

    private void showAnswerState(
            String prompt, String answer, String usedModelId, boolean fallbackUsed, String mcpToolsUsed) {
        lastAnswerText = answer;
        listeningSheet.setVisibility(View.GONE);
        answerSheet.setVisibility(View.VISIBLE);

        promptEchoText.setText(prompt);
        answerBodyText.setText(answer);
        String shortModel = GeminiModels.shortLabel(usedModelId);
        ttsStatusText.setText((prefs.isTtsEnabled() ? "Membacakan" : "Siap") + "  ·  " + shortModel);
        ttsStatusText.setTextColor(prefs.isTtsEnabled() ? GeminiTheme.ACCENT_MINT : GeminiTheme.INK_MUTED);

        boolean hasMcp = mcpToolsUsed != null && !mcpToolsUsed.trim().isEmpty();
        if (hasMcp || fallbackUsed) {
            StringBuilder note = new StringBuilder();
            if (hasMcp) {
                note.append("MCP: ").append(mcpToolsUsed.trim());
            }
            if (fallbackUsed) {
                if (note.length() > 0) {
                    note.append("  ·  ");
                }
                note.append("Dialihkan otomatis ke ").append(shortModel).append(" (server utama ramai)");
            }
            answerFallbackNote.setText(note.toString());
            answerFallbackNote.setVisibility(View.VISIBLE);
        } else {
            answerFallbackNote.setVisibility(View.GONE);
        }
        btnAskAgain.requestFocus();
    }
}
