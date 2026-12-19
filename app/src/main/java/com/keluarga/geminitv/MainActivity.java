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
import android.view.KeyEvent;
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
import com.keluarga.geminitv.ui.GradientTextView;
import com.keluarga.geminitv.ui.VoiceWaveView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Main Gemini TV screen unifying Screen 01 (Home Ready to Speak) and Screen 04 (Multi-Turn Chat Thread)
 * with authentic Google Gemini Dark Material 3 sidebar, model switcher, and 0 MB idle footprint.
 */
public final class MainActivity extends Activity {

    public static final String EXTRA_THREAD_ID = "extra_thread_id";
    private static final int REQ_RECORD_AUDIO = 101;

    private AppPrefs prefs;
    private ChatHistoryStore historyStore;
    private GeminiHttpClient httpClient;
    private TvVoiceHelper voiceHelper;
    private TvTtsHelper ttsHelper;
    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private ChatHistoryStore.ChatThread activeThread = null;
    private boolean isThinking = false;
    private String lastSpokenText = "";
    private GeminiHttpClient.RequestHandle activeRequest = null;
    private TextView liveStatusText = null;
    private TextView liveStreamBody = null;
    private String activeModelForRequest = "";
    private String lastUserPromptText = "";
    private String lastModelUsedId = "";

    // Sidebar views
    private TextView sidebarRecentHeader;
    private LinearLayout sidebarHistoryContainer;
    private TextView newChatBtn;
    private View sidebarSettingsBtn;

    // Top bar views
    private LinearLayout modelChipBtn;
    private TextView modelChipText;
    private TextView clockView;

    // Home vs Thread containers
    private LinearLayout homeContainer;
    private LinearLayout threadContainer;
    private ScrollView threadScrollView;
    private LinearLayout threadMessagesLayout;
    private LinearLayout followupChipsRow;

    // Prompt capsule controls (shared state across Home & Thread)
    private TextView homeCapsuleStatus;
    private VoiceWaveView homeVoiceWave;
    private GeminiShimmerBar homeCapsuleShimmer;
    private TextView homeSpeakBtn;
    private GeminiSparkleView heroSparkle;

    private TextView threadCapsuleStatus;
    private VoiceWaveView threadVoiceWave;
    private GeminiShimmerBar threadCapsuleShimmer;
    private TextView threadSpeakBtn;

    // Footer
    private TextView footerQuotaView;

    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            updateClock();
            mainHandler.postDelayed(this, 15_000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new AppPrefs(this);
        prefs.tryImportKeyFromDropFile(this);
        historyStore = new ChatHistoryStore(new File(getFilesDir(), "gemini_history.json"));
        historyStore.autoCleanIfOversized();
        httpClient = new GeminiHttpClient();

        ttsHelper = new TvTtsHelper(this, prefs.getTtsRate(), speaking -> {
            // Optional speaking indicator updates handled smoothly
        });
        voiceHelper = new TvVoiceHelper(this, new TvVoiceHelper.Listener() {
            @Override
            public void onReadyForSpeech() {
                setListeningUi(true, "Mendengarkan... silakan bicara ke mic remote");
            }

            @Override
            public void onRmsChanged(float rmsdB) {
                if (homeVoiceWave != null) {
                    homeVoiceWave.updateRmsDb(rmsdB);
                }
                if (threadVoiceWave != null) {
                    threadVoiceWave.updateRmsDb(rmsdB);
                }
            }

            @Override
            public void onPartialTranscript(String text) {
                setListeningUi(true, text);
            }

            @Override
            public void onFinalTranscript(String text) {
                setListeningUi(false, null);
                submitPrompt(text);
            }

            @Override
            public void onVoiceError(int errorCode, String friendlyMessage) {
                setListeningUi(false, null);
                Toast.makeText(MainActivity.this, friendlyMessage, Toast.LENGTH_LONG).show();
            }
        });

        setContentView(buildRootLayout());
        handleIncomingIntent(getIntent());
        refreshAllUi();
        syncHashmicroModelsQuietlyIfNeeded();
        mainHandler.post(clockTicker);

        if (activeThread == null && homeSpeakBtn != null) {
            homeSpeakBtn.requestFocus();
        } else if (threadSpeakBtn != null) {
            threadSpeakBtn.requestFocus();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
        refreshAllUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prefs.tryImportKeyFromDropFile(this)) {
            Toast.makeText(this, "Kunci API Gemini berhasil dimuat lokal.", Toast.LENGTH_SHORT).show();
        }
        if (ttsHelper != null) {
            ttsHelper.setSpeechRate(prefs.getTtsRate());
        }
        historyStore.trimToLimit(prefs.getHistoryLimit());
        if (activeThread != null) {
            ChatHistoryStore.ChatThread reloaded = historyStore.findById(activeThread.id);
            if (reloaded == null && prefs.getHistoryLimit() > 0) {
                activeThread = null;
            }
        }
        refreshAllUi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (voiceHelper != null && voiceHelper.isListening()) {
            voiceHelper.stopListening();
            setListeningUi(false, null);
        }
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacks(clockTicker);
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
        if (isThinking) {
            cancelActiveRequest(true);
            return;
        }
        if (voiceHelper != null && voiceHelper.isListening()) {
            voiceHelper.stopListening();
            setListeningUi(false, null);
            return;
        }
        if (ttsHelper != null) {
            ttsHelper.stop();
        }
        if (activeThread != null) {
            activeThread = null;
            refreshAllUi();
            if (homeSpeakBtn != null) {
                homeSpeakBtn.requestFocus();
            }
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                beginVoiceCapture();
            } else {
                Toast.makeText(this, "Izin mikrofon ditolak. Anda tetap bisa memakai tombol Ketik.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        String threadId = intent.getStringExtra(EXTRA_THREAD_ID);
        if (threadId != null && !threadId.isEmpty()) {
            ChatHistoryStore.ChatThread found = historyStore.findById(threadId);
            if (found != null) {
                activeThread = found;
            }
        }
    }

    private View buildRootLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(GeminiTheme.BG_CANVAS);

        // Left Gemini Sidebar Rail (174 dp wide ~ 348 px at 1080p)
        root.addView(buildSidebar(), new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 174), ViewGroup.LayoutParams.MATCH_PARENT));

        // 1px vertical hairline divider
        View vDiv = new View(this);
        vDiv.setBackgroundColor(GeminiTheme.LINE_DIVIDER);
        root.addView(vDiv, new LinearLayout.LayoutParams(
                Math.max(1, GeminiTheme.dp(this, 1)), ViewGroup.LayoutParams.MATCH_PARENT));

        // Right Main Area
        LinearLayout rightPane = new LinearLayout(this);
        rightPane.setOrientation(LinearLayout.VERTICAL);
        rightPane.setPadding(
                GeminiTheme.dp(this, 28),
                GeminiTheme.dp(this, 22),
                GeminiTheme.dp(this, 40),
                GeminiTheme.dp(this, 18));

        rightPane.addView(buildTopBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout centerHost = new FrameLayout(this);
        homeContainer = buildHomeView();
        threadContainer = buildThreadView();
        centerHost.addView(homeContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        centerHost.addView(threadContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams centerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        centerLp.topMargin = GeminiTheme.dp(this, 10);
        centerLp.bottomMargin = GeminiTheme.dp(this, 8);
        rightPane.addView(centerHost, centerLp);

        rightPane.addView(buildFooterBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(rightPane, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        return root;
    }

    private View buildSidebar() {
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setBackgroundColor(GeminiTheme.BG_SURFACE);
        side.setPadding(
                GeminiTheme.dp(this, 16),
                GeminiTheme.dp(this, 22),
                GeminiTheme.dp(this, 16),
                GeminiTheme.dp(this, 20));

        // Brand row
        LinearLayout brandRow = new LinearLayout(this);
        brandRow.setOrientation(LinearLayout.HORIZONTAL);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        GeminiSparkleView sIcon = new GeminiSparkleView(this);
        brandRow.addView(sIcon, new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 20), GeminiTheme.dp(this, 20)));

        TextView brandTxt = new TextView(this);
        brandTxt.setText("Gemini TV");
        brandTxt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        brandTxt.setTypeface(GeminiTheme.sansMedium());
        brandTxt.setTextColor(GeminiTheme.INK_PRIMARY);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.leftMargin = GeminiTheme.dp(this, 10);
        brandRow.addView(brandTxt, bLp);
        side.addView(brandRow);

        // + Obrolan Baru pill
        newChatBtn = new TextView(this);
        newChatBtn.setText("+  Obrolan Baru");
        newChatBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        newChatBtn.setTypeface(GeminiTheme.sansMedium());
        newChatBtn.setGravity(Gravity.CENTER);
        newChatBtn.setFocusable(true);
        newChatBtn.setClickable(true);
        newChatBtn.setPadding(GeminiTheme.dp(this, 12), GeminiTheme.dp(this, 9),
                GeminiTheme.dp(this, 12), GeminiTheme.dp(this, 9));
        newChatBtn.setBackground(GeminiTheme.focusablePillDrawable(
                this, GeminiTheme.BG_SURFACE_HIGH, GeminiTheme.LINE_SUBTLE, GeminiTheme.FOCUS_BLUE, 20f));
        newChatBtn.setTextColor(GeminiTheme.focusableTextColors(GeminiTheme.INK_PRIMARY, GeminiTheme.ON_FOCUS_NAVY));
        newChatBtn.setOnClickListener(v -> {
            if (isThinking) {
                cancelActiveRequest(false);
            }
            if (ttsHelper != null) {
                ttsHelper.stop();
            }
            activeThread = null;
            refreshAllUi();
            if (homeSpeakBtn != null) {
                homeSpeakBtn.requestFocus();
            }
        });
        LinearLayout.LayoutParams ncLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ncLp.topMargin = GeminiTheme.dp(this, 18);
        side.addView(newChatBtn, ncLp);

        // Recent section header
        sidebarRecentHeader = new TextView(this);
        sidebarRecentHeader.setText("Riwayat (maks. 10)");
        sidebarRecentHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        sidebarRecentHeader.setTypeface(GeminiTheme.sansMedium());
        sidebarRecentHeader.setTextColor(GeminiTheme.INK_MUTED);
        LinearLayout.LayoutParams rhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rhLp.topMargin = GeminiTheme.dp(this, 22);
        rhLp.bottomMargin = GeminiTheme.dp(this, 8);
        rhLp.leftMargin = GeminiTheme.dp(this, 6);
        side.addView(sidebarRecentHeader, rhLp);

        // Scrollable history list
        ScrollView histScroll = new ScrollView(this);
        histScroll.setVerticalScrollBarEnabled(false);
        sidebarHistoryContainer = new LinearLayout(this);
        sidebarHistoryContainer.setOrientation(LinearLayout.VERTICAL);
        histScroll.addView(sidebarHistoryContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        side.addView(histScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom hairline + Pengaturan Rp 0 pill
        View div = new View(this);
        div.setBackgroundColor(GeminiTheme.LINE_DIVIDER);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, GeminiTheme.dp(this, 1)));
        dLp.topMargin = GeminiTheme.dp(this, 10);
        dLp.bottomMargin = GeminiTheme.dp(this, 12);
        side.addView(div, dLp);

        LinearLayout setRow = new LinearLayout(this);
        setRow.setOrientation(LinearLayout.HORIZONTAL);
        setRow.setGravity(Gravity.CENTER_VERTICAL);
        setRow.setFocusable(true);
        setRow.setClickable(true);
        setRow.setPadding(GeminiTheme.dp(this, 12), GeminiTheme.dp(this, 9),
                GeminiTheme.dp(this, 12), GeminiTheme.dp(this, 9));
        setRow.setBackground(GeminiTheme.focusablePillDrawable(
                this, GeminiTheme.BG_SURFACE_HIGH, GeminiTheme.LINE_SUBTLE, GeminiTheme.FOCUS_BLUE, 18f));

        TextView setLbl = new TextView(this);
        setLbl.setText("Pengaturan");
        setLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        setLbl.setTypeface(GeminiTheme.sansMedium());
        setLbl.setTextColor(GeminiTheme.INK_PRIMARY);
        setRow.addView(setLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView freeBadge = new TextView(this);
        freeBadge.setText("Rp 0");
        freeBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        freeBadge.setTypeface(GeminiTheme.monoSemiBold(this));
        freeBadge.setTextColor(GeminiTheme.ACCENT_MINT);
        setRow.addView(freeBadge);

        setRow.setOnFocusChangeListener((v, hasFocus) -> {
            setLbl.setTextColor(hasFocus ? GeminiTheme.ON_FOCUS_NAVY : GeminiTheme.INK_PRIMARY);
            freeBadge.setTextColor(hasFocus ? GeminiTheme.ON_FOCUS_NAVY : GeminiTheme.ACCENT_MINT);
        });
        setRow.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        sidebarSettingsBtn = setRow;
        side.addView(setRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return side;
    }

    private View buildTopBar() {
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        // Focusable Model Switcher Chip (press OK or Left/Right to swap Free Tier models!)
        modelChipBtn = new LinearLayout(this);
        modelChipBtn.setOrientation(LinearLayout.HORIZONTAL);
        modelChipBtn.setGravity(Gravity.CENTER_VERTICAL);
        modelChipBtn.setFocusable(true);
        modelChipBtn.setClickable(true);
        modelChipBtn.setPadding(GeminiTheme.dp(this, 12), GeminiTheme.dp(this, 6),
                GeminiTheme.dp(this, 14), GeminiTheme.dp(this, 6));
        modelChipBtn.setBackground(GeminiTheme.focusablePillDrawable(
                this, GeminiTheme.BG_SURFACE, GeminiTheme.LINE_SUBTLE, GeminiTheme.FOCUS_BLUE, 16f));

        View dot = new View(this);
        dot.setBackground(GeminiTheme.roundedRect(this, GeminiTheme.ACCENT_MINT, 0, 4f));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 6), GeminiTheme.dp(this, 6));
        dotLp.rightMargin = GeminiTheme.dp(this, 8);
        modelChipBtn.addView(dot, dotLp);

        modelChipText = new TextView(this);
        modelChipText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        modelChipText.setTypeface(GeminiTheme.monoRegular(this));
        modelChipText.setTextColor(GeminiTheme.INK_SOFT);
        modelChipBtn.addView(modelChipText);

        modelChipBtn.setOnFocusChangeListener((v, hasFocus) -> {
            modelChipText.setTextColor(hasFocus ? GeminiTheme.ON_FOCUS_NAVY : GeminiTheme.INK_SOFT);
            dot.setBackground(GeminiTheme.roundedRect(this,
                    hasFocus ? GeminiTheme.ON_FOCUS_NAVY : GeminiTheme.ACCENT_MINT, 0, 4f));
        });
        modelChipBtn.setOnClickListener(v -> cycleModel(1));
        modelChipBtn.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    cycleModel(1);
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    cycleModel(-1);
                    return true;
                }
            }
            return false;
        });

        top.addView(modelChipBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Spacer
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        // Live Clock
        clockView = new TextView(this);
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        clockView.setTypeface(GeminiTheme.monoRegular(this));
        clockView.setTextColor(GeminiTheme.INK_SOFT);
        top.addView(clockView);

        return top;
    }

    private LinearLayout buildHomeView() {
        LinearLayout home = new LinearLayout(this);
        home.setOrientation(LinearLayout.VERTICAL);
        home.setGravity(Gravity.CENTER_VERTICAL);
        home.setPadding(GeminiTheme.dp(this, 52), 0, GeminiTheme.dp(this, 52), 0);

        // Hero Greeting row
        LinearLayout heroRow = new LinearLayout(this);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);

        heroSparkle = new GeminiSparkleView(this);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 26), GeminiTheme.dp(this, 26));
        spLp.rightMargin = GeminiTheme.dp(this, 14);
        heroRow.addView(heroSparkle, spLp);

        GradientTextView greeting = new GradientTextView(this);
        greeting.setText("Halo, ada yang bisa dibantu?");
        greeting.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f);
        greeting.setTypeface(GeminiTheme.sansMedium());
        heroRow.addView(greeting);
        home.addView(heroRow);

        TextView subtitle = new TextView(this);
        subtitle.setText("Tekan OK lalu bicara ke mic remote Xiaomi TV Anda");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subtitle.setTypeface(GeminiTheme.sansRegular());
        subtitle.setTextColor(GeminiTheme.INK_MUTED);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.leftMargin = GeminiTheme.dp(this, 40);
        subLp.topMargin = GeminiTheme.dp(this, 4);
        home.addView(subtitle, subLp);

        // Gemini Prompt Capsule
        View capsule = buildPromptCapsule(true);
        LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        capLp.topMargin = GeminiTheme.dp(this, 24);
        home.addView(capsule, capLp);

        // 2x2 Suggestion Cards
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(buildSuggestionCard(GeminiTheme.BRAND_BLUE,
                        "Resep wedang jahe hangat",
                        "Kuliner & minuman hangat keluarga",
                        "Resep wedang jahe hangat untuk masuk angin"),
                weightedCardLp(0, 8));
        row1.addView(buildSuggestionCard(GeminiTheme.BRAND_ROSE,
                        "Putar ceramah di YouTube TV",
                        "Cari video langsung dengan suara",
                        "Putar ceramah Ustadz Adi Hidayat di YouTube TV"),
                weightedCardLp(8, 0));
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1Lp.topMargin = GeminiTheme.dp(this, 20);
        home.addView(row1, r1Lp);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(buildSuggestionCard(GeminiTheme.BRAND_VIOLET,
                        "Tips menjaga kesehatan lansia",
                        "Jawaban singkat, dibacakan pelan",
                        "Berikan 3 tips sederhana menjaga kesehatan untuk orang tua di rumah"),
                weightedCardLp(0, 8));
        row2.addView(buildSuggestionCard(GeminiTheme.ACCENT_MINT,
                        "Doa sebelum tidur dan artinya",
                        "Atau katakan \"Buka Al-Qur'an\"",
                        "Tuliskan doa sebelum tidur beserta artinya secara ringkas"),
                weightedCardLp(8, 0));
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = GeminiTheme.dp(this, 12);
        home.addView(row2, r2Lp);

        return home;
    }

    private LinearLayout buildThreadView() {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(GeminiTheme.dp(this, 12), GeminiTheme.dp(this, 6), 0, 0);

        threadScrollView = new ScrollView(this);
        threadScrollView.setVerticalScrollBarEnabled(true);
        threadMessagesLayout = new LinearLayout(this);
        threadMessagesLayout.setOrientation(LinearLayout.VERTICAL);
        threadMessagesLayout.setPadding(0, GeminiTheme.dp(this, 4), GeminiTheme.dp(this, 8), GeminiTheme.dp(this, 12));
        threadScrollView.addView(threadMessagesLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        container.addView(threadScrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Follow-up chips row
        followupChipsRow = new LinearLayout(this);
        followupChipsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams chipsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipsLp.topMargin = GeminiTheme.dp(this, 8);
        chipsLp.bottomMargin = GeminiTheme.dp(this, 10);
        container.addView(followupChipsRow, chipsLp);

        // Bottom prompt capsule
        container.addView(buildPromptCapsule(false), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return container;
    }

    private View buildPromptCapsule(boolean isHome) {
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackground(GeminiTheme.roundedRect(
                this, GeminiTheme.BG_SURFACE, GeminiTheme.LINE_SUBTLE, 24f));

        GeminiShimmerBar shimmer = new GeminiShimmerBar(this);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, GeminiTheme.dp(this, 2));
        shLp.leftMargin = GeminiTheme.dp(this, 24);
        shLp.rightMargin = GeminiTheme.dp(this, 24);
        shell.addView(shimmer, shLp);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.HORIZONTAL);
        inner.setGravity(Gravity.CENTER_VERTICAL);
        inner.setPadding(GeminiTheme.dp(this, 20), GeminiTheme.dp(this, 10),
                GeminiTheme.dp(this, 12), GeminiTheme.dp(this, 10));

        VoiceWaveView wave = new VoiceWaveView(this);
        wave.setVisibility(View.GONE);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 28), GeminiTheme.dp(this, 22));
        wLp.rightMargin = GeminiTheme.dp(this, 12);
        inner.addView(wave, wLp);

        TextView statusTxt = new TextView(this);
        statusTxt.setText(isHome
                ? "Tanyakan apa saja dengan suara..."
                : "Tanya lanjutan ke Gemini dengan mic remote...");
        statusTxt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        statusTxt.setTypeface(GeminiTheme.sansRegular());
        statusTxt.setTextColor(GeminiTheme.INK_MUTED);
        statusTxt.setSingleLine(true);
        statusTxt.setEllipsize(TextUtils.TruncateAt.END);
        inner.addView(statusTxt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView typeBtn = GeminiTheme.createPillButton(this, "Ketik", false);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.leftMargin = GeminiTheme.dp(this, 8);
        typeBtn.setOnClickListener(v -> showTypePromptDialog());
        inner.addView(typeBtn, tbLp);

        TextView speakBtn = GeminiTheme.createPillButton(this, "Bicara (OK)", true);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.leftMargin = GeminiTheme.dp(this, 8);
        speakBtn.setOnClickListener(v -> onSpeakButtonClicked());
        inner.addView(speakBtn, sbLp);

        shell.addView(inner);

        if (isHome) {
            homeCapsuleShimmer = shimmer;
            homeVoiceWave = wave;
            homeCapsuleStatus = statusTxt;
            homeSpeakBtn = speakBtn;
        } else {
            threadCapsuleShimmer = shimmer;
            threadVoiceWave = wave;
            threadCapsuleStatus = statusTxt;
            threadSpeakBtn = speakBtn;
        }
        return shell;
    }

    private View buildSuggestionCard(int dotColor, String title, String subtitle, String promptToSend) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setFocusable(true);
        card.setClickable(true);
        card.setPadding(GeminiTheme.dp(this, 18), GeminiTheme.dp(this, 14),
                GeminiTheme.dp(this, 18), GeminiTheme.dp(this, 14));
        card.setBackground(GeminiTheme.focusableCardDrawable(this, GeminiTheme.BG_SURFACE, 14f));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        View dot = new View(this);
        dot.setBackground(GeminiTheme.roundedRect(this, dotColor, 0, 4f));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 6), GeminiTheme.dp(this, 6));
        dLp.rightMargin = GeminiTheme.dp(this, 10);
        titleRow.addView(dot, dLp);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        t.setTypeface(GeminiTheme.sansMedium());
        t.setTextColor(GeminiTheme.INK_PRIMARY);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(t);
        card.addView(titleRow);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        s.setTypeface(GeminiTheme.sansRegular());
        s.setTextColor(GeminiTheme.INK_MUTED);
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.leftMargin = GeminiTheme.dp(this, 16);
        sLp.topMargin = GeminiTheme.dp(this, 5);
        card.addView(s, sLp);

        card.setOnClickListener(v -> submitPrompt(promptToSend));
        return card;
    }

    private LinearLayout.LayoutParams weightedCardLp(int leftDp, int rightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = GeminiTheme.dp(this, leftDp);
        lp.rightMargin = GeminiTheme.dp(this, rightDp);
        return lp;
    }

    private View buildFooterBar() {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);

        TextView hint = new TextView(this);
        hint.setText("▲▼◀▶ Pilih   ·   OK Bicara / Buka   ·   Kembali");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        hint.setTypeface(GeminiTheme.sansRegular());
        hint.setTextColor(GeminiTheme.INK_MUTED);
        footer.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        footerQuotaView = new TextView(this);
        footerQuotaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        footerQuotaView.setTypeface(GeminiTheme.monoRegular(this));
        footerQuotaView.setTextColor(GeminiTheme.INK_MUTED);
        footer.addView(footerQuotaView);

        return footer;
    }

    private void refreshAllUi() {
        updateClock();
        GeminiModels.ModelInfo model = GeminiModels.findById(prefs.getModelId());
        modelChipText.setText(model.shortLabel + "  ·  " + GeminiModels.providerBadge(model.id));
        footerQuotaView.setText(prefs.formatFooterQuota());

        int histLimit = prefs.getHistoryLimit();
        sidebarRecentHeader.setText(histLimit <= 0
                ? "Riwayat dimatikan"
                : "Riwayat (maks. " + histLimit + ")");
        rebuildSidebarHistory();

        boolean showThread = activeThread != null;
        homeContainer.setVisibility(showThread ? View.GONE : View.VISIBLE);
        threadContainer.setVisibility(showThread ? View.VISIBLE : View.GONE);
        if (showThread) {
            rebuildThreadMessages();
        }
    }

    private void rebuildSidebarHistory() {
        sidebarHistoryContainer.removeAllViews();
        List<ChatHistoryStore.ChatThread> threads = historyStore.loadAll();
        if (threads.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Belum ada riwayat");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
            empty.setTextColor(GeminiTheme.INK_MUTED);
            empty.setPadding(GeminiTheme.dp(this, 6), GeminiTheme.dp(this, 6), 0, 0);
            sidebarHistoryContainer.addView(empty);
            return;
        }

        for (ChatHistoryStore.ChatThread t : threads) {
            boolean isActive = activeThread != null && t.id.equals(activeThread.id);
            TextView item = new TextView(this);
            item.setText(t.title);
            item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
            item.setTypeface(isActive ? GeminiTheme.sansMedium() : GeminiTheme.sansRegular());
            item.setSingleLine(true);
            item.setEllipsize(TextUtils.TruncateAt.END);
            item.setFocusable(true);
            item.setClickable(true);
            item.setPadding(GeminiTheme.dp(this, 10), GeminiTheme.dp(this, 8),
                    GeminiTheme.dp(this, 10), GeminiTheme.dp(this, 8));

            int normalFill = isActive ? GeminiTheme.BG_ACTIVE_SIDEBAR : 0x00000000;
            int normalStroke = isActive ? GeminiTheme.LINE_FOCUS_SUBTLE : 0;
            item.setBackground(GeminiTheme.focusablePillDrawable(
                    this, normalFill, normalStroke, GeminiTheme.FOCUS_BLUE, 12f));
            item.setTextColor(GeminiTheme.focusableTextColors(
                    isActive ? GeminiTheme.FOCUS_BLUE : GeminiTheme.INK_SOFT,
                    GeminiTheme.ON_FOCUS_NAVY));

            item.setOnClickListener(v -> {
                if (isThinking) {
                    cancelActiveRequest(false);
                }
                if (ttsHelper != null) {
                    ttsHelper.stop();
                }
                activeThread = t;
                refreshAllUi();
                if (threadSpeakBtn != null) {
                    threadSpeakBtn.requestFocus();
                }
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = GeminiTheme.dp(this, 4);
            sidebarHistoryContainer.addView(item, lp);
        }
    }

    private void rebuildThreadMessages() {
        threadMessagesLayout.removeAllViews();
        followupChipsRow.removeAllViews();
        liveStatusText = null;
        liveStreamBody = null;
        if (activeThread == null) {
            return;
        }

        String latestModelAnswer = "";
        String latestUserPrompt = "";
        String latestModelId = "";
        View lastTurnAnchor = null;
        for (ChatHistoryStore.ChatMessage m : activeThread.messages) {
            if ("user".equals(m.role)) {
                lastTurnAnchor = addUserBubble(m.text);
                latestUserPrompt = m.text;
            } else {
                addGeminiMessage(m.text, m.modelId, m.fallbackUsed, m.mcpToolsUsed);
                latestModelAnswer = m.text;
                if (m.modelId != null && !m.modelId.isEmpty()) {
                    latestModelId = m.modelId;
                }
            }
        }
        if (!latestUserPrompt.isEmpty()) {
            lastUserPromptText = latestUserPrompt;
        }
        if (!latestModelId.isEmpty()) {
            lastModelUsedId = latestModelId;
        }

        if (threadSpeakBtn != null) {
            threadSpeakBtn.setText(isThinking ? "Batal" : "Bicara (OK)");
        }

        if (isThinking) {
            addThinkingIndicator();
        } else if (!latestModelAnswer.isEmpty()) {
            lastSpokenText = latestModelAnswer;
            addFollowupChips(latestModelAnswer);
        }

        final View anchor = lastTurnAnchor;
        threadScrollView.post(() -> {
            if (anchor != null) {
                threadScrollView.smoothScrollTo(0, Math.max(0, anchor.getTop() - GeminiTheme.dp(this, 4)));
            } else {
                threadScrollView.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private View addUserBubble(String text) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);

        TextView bubble = new TextView(this);
        bubble.setText(text);
        bubble.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        bubble.setTypeface(GeminiTheme.sansRegular());
        bubble.setTextColor(GeminiTheme.INK_PRIMARY);
        bubble.setMaxWidth(GeminiTheme.dp(this, 460));
        bubble.setPadding(GeminiTheme.dp(this, 16), GeminiTheme.dp(this, 10),
                GeminiTheme.dp(this, 16), GeminiTheme.dp(this, 10));
        bubble.setBackground(GeminiTheme.roundedRect(this, GeminiTheme.BG_SURFACE_HIGH, 0, 18f));
        row.addView(bubble);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = GeminiTheme.dp(this, 14);
        threadMessagesLayout.addView(row, lp);
        return row;
    }

    private void addGeminiMessage(String text, String usedModelId, boolean fallbackUsed, String mcpToolsUsed) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);

        GeminiSparkleView sp = new GeminiSparkleView(this);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 18), GeminiTheme.dp(this, 18));
        spLp.topMargin = GeminiTheme.dp(this, 3);
        spLp.rightMargin = GeminiTheme.dp(this, 14);
        row.addView(sp, spLp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        String[] paragraphs = text.split("\\n\\n+");
        for (int i = 0; i < paragraphs.length; i++) {
            String para = paragraphs[i].trim();
            if (para.isEmpty()) {
                continue;
            }
            TextView body = new TextView(this);
            body.setText(para);
            body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            body.setTypeface(GeminiTheme.sansRegular());
            body.setTextColor(GeminiTheme.INK_PRIMARY);
            body.setLineSpacing(GeminiTheme.dp(this, 4), 1.0f);
            body.setFocusable(true);
            body.setPadding(GeminiTheme.dp(this, 8), GeminiTheme.dp(this, 4),
                    GeminiTheme.dp(this, 8), GeminiTheme.dp(this, 4));
            body.setBackground(GeminiTheme.focusablePillDrawable(
                    this, 0x00000000, 0, 0xFF1E2633, 10f));
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                pLp.topMargin = GeminiTheme.dp(this, 6);
            }
            col.addView(body, pLp);
        }

        boolean hasMcp = mcpToolsUsed != null && !mcpToolsUsed.trim().isEmpty();
        if ((usedModelId != null && !usedModelId.isEmpty()) || hasMcp) {
            TextView meta = new TextView(this);
            StringBuilder metaText = new StringBuilder();
            if (usedModelId != null && !usedModelId.isEmpty()) {
                String label = GeminiModels.shortLabel(usedModelId);
                metaText.append(fallbackUsed
                        ? ("Dialihkan otomatis ke " + label + " (server utama ramai)")
                        : label);
            }
            if (hasMcp) {
                if (metaText.length() > 0) {
                    metaText.append("  ·  ");
                }
                metaText.append("MCP: ").append(mcpToolsUsed.trim());
            }
            meta.setText(metaText.toString());
            meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            meta.setTypeface(GeminiTheme.monoRegular(this));
            meta.setTextColor((fallbackUsed || hasMcp) ? GeminiTheme.ACCENT_MINT : GeminiTheme.INK_MUTED);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mLp.topMargin = GeminiTheme.dp(this, 6);
            col.addView(meta, mLp);
        }

        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = GeminiTheme.dp(this, 18);
        threadMessagesLayout.addView(row, lp);
    }

    private void addThinkingIndicator() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);

        GeminiSparkleView sp = new GeminiSparkleView(this);
        sp.setAnimating(true);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 18), GeminiTheme.dp(this, 18));
        spLp.topMargin = GeminiTheme.dp(this, 3);
        spLp.rightMargin = GeminiTheme.dp(this, 14);
        row.addView(sp, spLp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        String reqModel = !activeModelForRequest.isEmpty() ? activeModelForRequest : prefs.getModelId();
        liveStatusText = new TextView(this);
        liveStatusText.setText(GeminiModels.shortLabel(reqModel) + " sedang menyiapkan jawaban...");
        liveStatusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        liveStatusText.setTypeface(GeminiTheme.monoRegular(this));
        liveStatusText.setTextColor(GeminiTheme.FOCUS_BLUE);
        col.addView(liveStatusText);

        liveStreamBody = new TextView(this);
        liveStreamBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        liveStreamBody.setTypeface(GeminiTheme.sansRegular());
        liveStreamBody.setTextColor(GeminiTheme.INK_PRIMARY);
        liveStreamBody.setLineSpacing(GeminiTheme.dp(this, 4), 1.0f);
        liveStreamBody.setVisibility(View.GONE);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = GeminiTheme.dp(this, 6);
        col.addView(liveStreamBody, bodyLp);

        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        threadMessagesLayout.addView(row);
    }

    private void addFollowupChips(String latestAnswer) {
        TextView replay = GeminiTheme.createSmallChipButton(this, "Bacakan ulang");
        replay.setOnClickListener(v -> {
            if (ttsHelper != null) {
                ttsHelper.speak(latestAnswer);
            }
        });
        followupChipsRow.addView(replay);

        if (!lastUserPromptText.isEmpty()) {
            String baseModel = !lastModelUsedId.isEmpty() ? lastModelUsedId : prefs.getModelId();
            GeminiModels.ModelInfo alt = GeminiModels.suggestAlternateModel(
                    baseModel, prefs.hasHashmicroApiKey(), prefs.hasApiKey());
            if (alt != null && !alt.id.equals(baseModel)) {
                TextView retryAlt = GeminiTheme.createSmallChipButton(this, "Coba di " + alt.shortLabel);
                LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                aLp.leftMargin = GeminiTheme.dp(this, 8);
                final String retryPrompt = lastUserPromptText;
                final String retryModelId = alt.id;
                retryAlt.setOnClickListener(v -> submitPromptWithModel(retryPrompt, retryModelId));
                followupChipsRow.addView(retryAlt, aLp);
            }
        }

        TextView deeper = GeminiTheme.createSmallChipButton(this, "Lebih mendalam");
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.leftMargin = GeminiTheme.dp(this, 8);
        deeper.setOnClickListener(v -> submitPrompt("Tolong jelaskan topik tadi secara lebih lengkap, runtut, dan beri contoh praktisnya."));
        followupChipsRow.addView(deeper, sLp);

        TextView yt = GeminiTheme.createSmallChipButton(this, "Cari YouTube");
        LinearLayout.LayoutParams yLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        yLp.leftMargin = GeminiTheme.dp(this, 8);
        yt.setOnClickListener(v -> {
            String topic = activeThread != null ? activeThread.title : "resep masakan";
            String msg = LocalTvActions.execute(this,
                    new LocalTvActions.Action(LocalTvActions.ActionType.SEARCH_YOUTUBE, topic, ""));
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });
        followupChipsRow.addView(yt, yLp);
    }

    private void cycleModel(int delta) {
        GeminiModels.ModelInfo next = GeminiModels.cycle(prefs.getModelId(), delta);
        prefs.setModelId(next.id);
        refreshAllUi();
        Toast.makeText(this, "Model aktif: " + next.label, Toast.LENGTH_SHORT).show();
    }

    private void onSpeakButtonClicked() {
        if (isThinking) {
            cancelActiveRequest(true);
            return;
        }
        if (ttsHelper != null) {
            ttsHelper.stop();
        }
        if (voiceHelper.isListening()) {
            voiceHelper.finishAndSubmit();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, REQ_RECORD_AUDIO);
            return;
        }
        beginVoiceCapture();
    }

    private void cancelActiveRequest(boolean showFeedback) {
        if (activeRequest != null) {
            activeRequest.cancel();
            activeRequest = null;
        }
        isThinking = false;
        activeModelForRequest = "";
        if (threadCapsuleShimmer != null) {
            threadCapsuleShimmer.setShimmering(false);
        }
        if (homeCapsuleShimmer != null) {
            homeCapsuleShimmer.setShimmering(false);
        }
        if (activeThread != null && !activeThread.messages.isEmpty()) {
            int lastIdx = activeThread.messages.size() - 1;
            if ("user".equals(activeThread.messages.get(lastIdx).role)) {
                activeThread.messages.remove(lastIdx);
            }
            if (activeThread.messages.isEmpty()) {
                activeThread = null;
            }
        }
        refreshAllUi();
        if (showFeedback) {
            Toast.makeText(this, "Permintaan dibatalkan.", Toast.LENGTH_SHORT).show();
        }
        if (activeThread != null && threadSpeakBtn != null) {
            threadSpeakBtn.requestFocus();
        } else if (homeSpeakBtn != null) {
            homeSpeakBtn.requestFocus();
        }
    }

    private void beginVoiceCapture() {
        setListeningUi(true, "Mendengarkan... silakan bicara ke mic remote");
        voiceHelper.startListening();
    }

    private void setListeningUi(boolean active, String transcript) {
        if (heroSparkle != null) {
            heroSparkle.setAnimating(active);
        }
        if (homeVoiceWave != null) {
            homeVoiceWave.setVisibility(active ? View.VISIBLE : View.GONE);
            homeVoiceWave.setActive(active);
        }
        if (threadVoiceWave != null) {
            threadVoiceWave.setVisibility(active ? View.VISIBLE : View.GONE);
            threadVoiceWave.setActive(active);
        }
        if (homeCapsuleShimmer != null) {
            homeCapsuleShimmer.setShimmering(active || isThinking);
        }
        if (threadCapsuleShimmer != null) {
            threadCapsuleShimmer.setShimmering(active || isThinking);
        }
        if (homeSpeakBtn != null) {
            homeSpeakBtn.setText(active ? "Selesai" : "Bicara (OK)");
        }
        if (threadSpeakBtn != null) {
            threadSpeakBtn.setText(active ? "Selesai" : "Bicara (OK)");
        }
        if (homeCapsuleStatus != null) {
            homeCapsuleStatus.setText(active && transcript != null
                    ? transcript
                    : "Tanyakan apa saja dengan suara...");
            homeCapsuleStatus.setTextColor(active ? GeminiTheme.INK_PRIMARY : GeminiTheme.INK_MUTED);
        }
        if (threadCapsuleStatus != null) {
            threadCapsuleStatus.setText(active && transcript != null
                    ? transcript
                    : "Tanya lanjutan ke Gemini dengan mic remote...");
            threadCapsuleStatus.setTextColor(active ? GeminiTheme.INK_PRIMARY : GeminiTheme.INK_MUTED);
        }
    }

    private void showTypePromptDialog() {
        EditText input = new EditText(this);
        input.setHint("Tulis pertanyaan untuk Gemini...");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setTextColor(GeminiTheme.INK_PRIMARY);
        input.setHintTextColor(GeminiTheme.INK_MUTED);
        input.setSingleLine(false);
        input.setMaxLines(3);

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Tanya Gemini TV")
                .setView(input)
                .setPositiveButton("Kirim", (d, w) -> {
                    String text = input.getText().toString().trim();
                    if (!text.isEmpty()) {
                        submitPrompt(text);
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void submitPrompt(String prompt) {
        submitPromptWithModel(prompt, prefs.getModelId());
    }

    private void submitPromptWithModel(String prompt, String overrideModelId) {
        if (prompt == null || prompt.trim().isEmpty() || isThinking) {
            return;
        }
        String cleanPrompt = prompt.trim();

        // 1. Check fast local TV actions first (0 quota, instant!)
        if (prefs.isLocalActionsEnabled()) {
            LocalTvActions.Action local = LocalTvActions.detect(cleanPrompt);
            if (local != null) {
                String res = LocalTvActions.execute(this, local);
                Toast.makeText(this, res, Toast.LENGTH_SHORT).show();
                if (prefs.isTtsEnabled() && ttsHelper != null) {
                    ttsHelper.speak(res);
                }
                return;
            }
        }

        // 2. Check API key for target provider & local daily guard
        final String modelId = (overrideModelId != null && !overrideModelId.isEmpty())
                ? overrideModelId
                : prefs.getModelId();
        if (!prefs.hasActiveKeyForModel(modelId) && !prefs.hasAnyApiKey()) {
            Toast.makeText(this,
                    "Kunci API belum diatur. Membuka menu Pengaturan...",
                    Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }
        if (prefs.isDailyLimitReached()) {
            Toast.makeText(this,
                    "Batas kuota harian lokal (" + prefs.getDailyLimit()
                            + " tanya) tercapai. Ubah di Pengaturan jika perlu.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        // 3. Optimistically display user message & streaming thinking state
        final ChatHistoryStore.ChatThread priorSnapshot = activeThread;
        if (activeThread == null) {
            activeThread = new ChatHistoryStore.ChatThread(
                    java.util.UUID.randomUUID().toString(),
                    ChatHistoryStore.makeTitle(cleanPrompt),
                    System.currentTimeMillis());
        }
        activeThread.messages.add(new ChatHistoryStore.ChatMessage(
                "user", cleanPrompt, "", false, System.currentTimeMillis()));
        isThinking = true;
        activeModelForRequest = modelId;
        lastUserPromptText = cleanPrompt;
        final GeminiHttpClient.RequestHandle handle = new GeminiHttpClient.RequestHandle();
        activeRequest = handle;
        if (threadCapsuleShimmer != null) {
            threadCapsuleShimmer.setShimmering(true);
        }
        refreshAllUi();
        if (threadSpeakBtn != null) {
            threadSpeakBtn.requestFocus();
        }

        final GeminiHttpClient.Credentials creds = new GeminiHttpClient.Credentials(
                prefs.getApiKey(), prefs.getHashmicroApiKey(), prefs.getHashmicroBaseUrl());
        final GeminiHttpClient.McpConfig mcpConfig = new GeminiHttpClient.McpConfig(
                prefs.isMcpEnabled(), prefs.getMcpUrl(), prefs.getMcpToken(), prefs.getMcpConfirmMode());
        final String style = prefs.getAnswerStyle();
        final boolean autoFallback = prefs.isAutoFallbackEnabled();
        final String targetThreadId = activeThread.id;

        final GeminiHttpClient.ProgressListener progress = new GeminiHttpClient.ProgressListener() {
            @Override
            public void onStatusUpdate(String statusMessage) {
                mainHandler.post(() -> {
                    if (handle == activeRequest && !handle.isCancelled() && liveStatusText != null) {
                        liveStatusText.setText(statusMessage);
                    }
                });
            }

            @Override
            public void onStreamText(String partialDisplayText) {
                mainHandler.post(() -> {
                    if (handle == activeRequest && !handle.isCancelled() && liveStreamBody != null
                            && partialDisplayText != null && !partialDisplayText.isEmpty()) {
                        if (liveStreamBody.getVisibility() != View.VISIBLE) {
                            liveStreamBody.setVisibility(View.VISIBLE);
                            if (liveStatusText != null) {
                                liveStatusText.setText(GeminiModels.shortLabel(modelId) + " sedang menulis...");
                            }
                        }
                        liveStreamBody.setText(partialDisplayText);
                    }
                });
            }
        };

        networkExecutor.execute(() -> {
            GeminiHttpClient.AskResult result = httpClient.ask(
                    creds, modelId, cleanPrompt, style, priorSnapshot, autoFallback,
                    mcpConfig, this::confirmMcpToolOnUiThread, progress, handle);
            mainHandler.post(() -> {
                if (handle != activeRequest || handle.isCancelled() || result.cancelled) {
                    return;
                }
                activeRequest = null;
                isThinking = false;
                activeModelForRequest = "";
                if (threadCapsuleShimmer != null) {
                    threadCapsuleShimmer.setShimmering(false);
                }
                if (result.ok) {
                    prefs.incrementDailyUsed();
                    lastModelUsedId = result.usedModelId;
                    activeThread = historyStore.recordTurn(
                            targetThreadId,
                            cleanPrompt,
                            result.displayText,
                            result.usedModelId,
                            result.interactionId,
                            result.fallbackUsed,
                            result.mcpToolsUsed,
                            prefs.getHistoryLimit(),
                            System.currentTimeMillis());
                    refreshAllUi();
                    if (prefs.isTtsEnabled() && ttsHelper != null) {
                        ttsHelper.speak(result.displayText);
                    }
                    if (threadSpeakBtn != null) {
                        threadSpeakBtn.requestFocus();
                    }
                } else {
                    if (activeThread != null) {
                        activeThread.messages.add(new ChatHistoryStore.ChatMessage(
                                "model", result.errorMessage, result.usedModelId, false, "", System.currentTimeMillis()));
                    }
                    refreshAllUi();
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

    private void syncHashmicroModelsQuietlyIfNeeded() {
        if (!prefs.hasHashmicroApiKey() || !GeminiModels.getDynamicHashmicroModelIds().isEmpty()) {
            return;
        }
        final String baseUrl = prefs.getHashmicroBaseUrl();
        final String hmKey = prefs.getHashmicroApiKey();
        networkExecutor.execute(() -> {
            GeminiHttpClient.SyncModelsResult res = httpClient.syncHashmicroModels(baseUrl, hmKey);
            if (res.ok && !res.modelIds.isEmpty()) {
                mainHandler.post(() -> {
                    prefs.saveDynamicHashmicroModels(res.modelIds);
                    refreshAllUi();
                });
            }
        });
    }

    private void updateClock() {
        if (clockView != null) {
            clockView.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        }
    }
}
