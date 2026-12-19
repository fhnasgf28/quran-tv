package com.keluarga.geminitv;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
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
import com.keluarga.geminitv.ui.QuotaBarView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Screen 05 (Pengaturan, Multi-Provider & Kuota):
 * Supports both HashMicro Alt (OpenAI Responses + live /v1/models sync) and Google Gemini Free Tier,
 * longer TV-friendly answer styles, local 10-chat history cap, and copy-paste API key editing.
 */
public final class SettingsActivity extends Activity {

    private AppPrefs prefs;
    private ChatHistoryStore historyStore;
    private GeminiHttpClient httpClient;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView clockView;
    private TextView quotaBigNum;
    private QuotaBarView quotaBar;
    private TextView statStorageVal;
    private TextView hmKeyMaskedText;
    private TextView geminiKeyMaskedText;
    private TextView apiStatusFeedback;

    // Right card value labels
    private TextView valModel;
    private TextView valSyncModels;
    private TextView valFallback;
    private TextView valStyle;
    private TextView valTts;
    private TextView valTtsRate;
    private TextView valLocalActions;
    private TextView valHistoryLimit;
    private TextView valDailyLimit;
    private TextView valShortcut;
    private TextView valClearHistory;
    private TextView valMcpEnabled;
    private TextView valMcpUrl;
    private TextView valMcpToken;
    private TextView valMcpConfirm;
    private TextView valMcpTest;
    private View firstRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new AppPrefs(this);
        prefs.tryImportKeyFromDropFile(this);
        historyStore = new ChatHistoryStore(new File(getFilesDir(), "gemini_history.json"));
        historyStore.autoCleanIfOversized();
        httpClient = new GeminiHttpClient();

        setContentView(buildRootLayout());
        refreshValues();
        if (firstRow != null) {
            firstRow.requestFocus();
        }
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private View buildRootLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(GeminiTheme.BG_CANVAS);
        root.setPadding(
                GeminiTheme.dp(this, 44),
                GeminiTheme.dp(this, 22),
                GeminiTheme.dp(this, 44),
                GeminiTheme.dp(this, 16));

        root.addView(buildHeader(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams colsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        colsLp.topMargin = GeminiTheme.dp(this, 16);
        colsLp.bottomMargin = GeminiTheme.dp(this, 12);

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 44f);
        leftLp.rightMargin = GeminiTheme.dp(this, 18);
        cols.addView(buildLeftQuotaCard(), leftLp);

        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 56f);
        cols.addView(buildRightPrefsCard(), rightLp);

        root.addView(cols, colsLp);
        root.addView(buildFooter(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return root;
    }

    private View buildHeader() {
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        GeminiSparkleView sp = new GeminiSparkleView(this);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 20), GeminiTheme.dp(this, 20));
        spLp.rightMargin = GeminiTheme.dp(this, 12);
        hdr.addView(sp, spLp);

        TextView title = new TextView(this);
        title.setText("Gemini TV  ·  Pengaturan");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        title.setTypeface(GeminiTheme.sansMedium());
        title.setTextColor(GeminiTheme.INK_PRIMARY);
        hdr.addView(title);

        LinearLayout badge = new LinearLayout(this);
        badge.setOrientation(LinearLayout.HORIZONTAL);
        badge.setGravity(Gravity.CENTER_VERTICAL);
        badge.setPadding(GeminiTheme.dp(this, 12), GeminiTheme.dp(this, 5),
                GeminiTheme.dp(this, 14), GeminiTheme.dp(this, 5));
        badge.setBackground(GeminiTheme.roundedRect(
                this, GeminiTheme.BG_SURFACE, GeminiTheme.LINE_SUBTLE, 16f));

        View dot = new View(this);
        dot.setBackground(GeminiTheme.roundedRect(this, GeminiTheme.ACCENT_MINT, 0, 4f));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                GeminiTheme.dp(this, 6), GeminiTheme.dp(this, 6));
        dLp.rightMargin = GeminiTheme.dp(this, 8);
        badge.addView(dot, dLp);

        TextView bTxt = new TextView(this);
        bTxt.setText("HashMicro Alt + Gemini Free");
        bTxt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        bTxt.setTypeface(GeminiTheme.monoRegular(this));
        bTxt.setTextColor(GeminiTheme.ACCENT_MINT);
        badge.addView(bTxt);

        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.leftMargin = GeminiTheme.dp(this, 18);
        hdr.addView(badge, bLp);

        hdr.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        clockView = new TextView(this);
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        clockView.setTypeface(GeminiTheme.monoRegular(this));
        clockView.setTextColor(GeminiTheme.INK_SOFT);
        hdr.addView(clockView);

        return hdr;
    }

    private View buildLeftQuotaCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(GeminiTheme.roundedRect(
                this, GeminiTheme.BG_SURFACE, GeminiTheme.LINE_SUBTLE, 16f));

        GeminiShimmerBar topShimmer = new GeminiShimmerBar(this);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, GeminiTheme.dp(this, 2));
        shLp.leftMargin = GeminiTheme.dp(this, 16);
        shLp.rightMargin = GeminiTheme.dp(this, 16);
        card.addView(topShimmer, shLp);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(GeminiTheme.dp(this, 20), GeminiTheme.dp(this, 16),
                GeminiTheme.dp(this, 20), GeminiTheme.dp(this, 16));

        TextView hdr = new TextView(this);
        hdr.setText("Penggunaan & Penyimpanan Lokal");
        hdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        hdr.setTypeface(GeminiTheme.sansMedium());
        hdr.setTextColor(GeminiTheme.INK_MUTED);
        body.addView(hdr);

        LinearLayout numRow = new LinearLayout(this);
        numRow.setOrientation(LinearLayout.HORIZONTAL);
        numRow.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nLp.topMargin = GeminiTheme.dp(this, 4);

        quotaBigNum = new TextView(this);
        quotaBigNum.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f);
        quotaBigNum.setTypeface(GeminiTheme.monoSemiBold(this));
        quotaBigNum.setTextColor(GeminiTheme.INK_PRIMARY);
        numRow.addView(quotaBigNum);

        TextView unit = new TextView(this);
        unit.setText("  pertanyaan hari ini");
        unit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        unit.setTypeface(GeminiTheme.sansRegular());
        unit.setTextColor(GeminiTheme.INK_MUTED);
        unit.setPadding(0, 0, 0, GeminiTheme.dp(this, 4));
        numRow.addView(unit);
        body.addView(numRow, nLp);

        quotaBar = new QuotaBarView(this);
        LinearLayout.LayoutParams qbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, GeminiTheme.dp(this, 4));
        qbLp.topMargin = GeminiTheme.dp(this, 10);
        body.addView(quotaBar, qbLp);

        body.addView(hairline(12, 12));

        LinearLayout statsRow = new LinearLayout(this);
        statsRow.setOrientation(LinearLayout.HORIZONTAL);
        statsRow.addView(buildStatCol("Penyimpanan (auto < 1 MB)", "0 KB", GeminiTheme.INK_PRIMARY, v -> statStorageVal = v),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statsRow.addView(buildStatCol("RAM Idle", "0 MB", GeminiTheme.ACCENT_MINT, null),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(statsRow);

        body.addView(hairline(12, 12));

        TextView keyTitle = new TextView(this);
        keyTitle.setText("Kunci API Privat (Tersimpan Lokal di TV)");
        keyTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        keyTitle.setTypeface(GeminiTheme.sansMedium());
        keyTitle.setTextColor(GeminiTheme.INK_PRIMARY);
        body.addView(keyTitle);

        hmKeyMaskedText = createKeyDisplayBox();
        LinearLayout.LayoutParams hmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hmLp.topMargin = GeminiTheme.dp(this, 6);
        body.addView(hmKeyMaskedText, hmLp);

        geminiKeyMaskedText = createKeyDisplayBox();
        LinearLayout.LayoutParams gmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gmLp.topMargin = GeminiTheme.dp(this, 6);
        body.addView(geminiKeyMaskedText, gmLp);

        apiStatusFeedback = new TextView(this);
        apiStatusFeedback.setText("Gunakan keyboard HP (Google TV Remote) untuk copy-paste kunci API kapan saja.");
        apiStatusFeedback.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        apiStatusFeedback.setTypeface(GeminiTheme.sansRegular());
        apiStatusFeedback.setTextColor(GeminiTheme.INK_MUTED);
        apiStatusFeedback.setLineSpacing(GeminiTheme.dp(this, 2), 1.0f);
        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fbLp.topMargin = GeminiTheme.dp(this, 8);
        body.addView(apiStatusFeedback, fbLp);

        body.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        // Action pills row 1: Uji Koneksi
        TextView btnTest = GeminiTheme.createPillButton(this, "Uji Koneksi & Sinkron Model", false);
        btnTest.setOnClickListener(v -> runApiConnectionAndSync());
        LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        testLp.bottomMargin = GeminiTheme.dp(this, 8);
        body.addView(btnTest, testLp);

        // Action pills row 2: Edit HashMicro Key & Edit Gemini Key
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView btnEditHm = GeminiTheme.createPillButton(this, "Key HashMicro", false);
        btnEditHm.setOnClickListener(v -> showEditKeyDialog(true));
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.rightMargin = GeminiTheme.dp(this, 8);
        btnRow.addView(btnEditHm, b1Lp);

        TextView btnEditGem = GeminiTheme.createPillButton(this, "Key Gemini", false);
        btnEditGem.setOnClickListener(v -> showEditKeyDialog(false));
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btnRow.addView(btnEditGem, b2Lp);

        body.addView(btnRow);
        card.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        return card;
    }

    private TextView createKeyDisplayBox() {
        TextView tv = new TextView(this);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        tv.setTypeface(GeminiTheme.monoRegular(this));
        tv.setTextColor(GeminiTheme.FOCUS_BLUE);
        tv.setSingleLine(true);
        tv.setPadding(GeminiTheme.dp(this, 10), GeminiTheme.dp(this, 7),
                GeminiTheme.dp(this, 10), GeminiTheme.dp(this, 7));
        tv.setBackground(GeminiTheme.roundedRect(
                this, GeminiTheme.BG_CANVAS, GeminiTheme.LINE_SUBTLE, 9f));
        return tv;
    }

    private interface TextViewReceiver {
        void accept(TextView tv);
    }

    private View buildStatCol(String label, String val, int valColor, TextViewReceiver capture) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        l.setTypeface(GeminiTheme.sansRegular());
        l.setTextColor(GeminiTheme.INK_MUTED);
        col.addView(l);

        TextView v = new TextView(this);
        v.setText(val);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        v.setTypeface(GeminiTheme.monoSemiBold(this));
        v.setTextColor(valColor);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.topMargin = GeminiTheme.dp(this, 3);
        col.addView(v, vLp);

        if (capture != null) {
            capture.accept(v);
        }
        return col;
    }

    private View buildRightPrefsCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(GeminiTheme.roundedRect(
                this, GeminiTheme.BG_SURFACE, GeminiTheme.LINE_SUBTLE, 16f));
        card.setPadding(GeminiTheme.dp(this, 20), GeminiTheme.dp(this, 16),
                GeminiTheme.dp(this, 20), GeminiTheme.dp(this, 12));

        TextView title = new TextView(this);
        title.setText("Preferensi Model, Panjang Jawaban, Suara & Riwayat");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        title.setTypeface(GeminiTheme.sansMedium());
        title.setTextColor(GeminiTheme.INK_MUTED);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.bottomMargin = GeminiTheme.dp(this, 8);
        card.addView(title, tLp);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);

        firstRow = addSettingRow(rows, "Model AI aktif", v -> valModel = v,
                GeminiTheme.FOCUS_BLUE, true, delta -> {
                    GeminiModels.ModelInfo next = GeminiModels.cycle(prefs.getModelId(), delta);
                    prefs.setModelId(next.id);
                    refreshValues();
                });
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Sinkron daftar model HashMicro", v -> valSyncModels = v,
                GeminiTheme.ACCENT_MINT, false, delta -> runHashmicroModelSyncOnly());
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Status MCP Server", v -> valMcpEnabled = v,
                GeminiTheme.ACCENT_MINT, false, delta -> {
                    prefs.setMcpEnabled(!prefs.isMcpToggleOn());
                    refreshValues();
                });
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "MCP Server URL (HTTPS)", v -> valMcpUrl = v,
                GeminiTheme.FOCUS_BLUE, false, delta -> showEditMcpUrlDialog());
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "MCP Bearer Token", v -> valMcpToken = v,
                GeminiTheme.INK_SOFT, false, delta -> showEditMcpTokenDialog());
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Konfirmasi eksekusi MCP", v -> valMcpConfirm = v,
                GeminiTheme.INK_SOFT, false, delta -> {
                    prefs.cycleMcpConfirmMode(delta);
                    refreshValues();
                });
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Uji & Cek Tool MCP Server", v -> valMcpTest = v,
                GeminiTheme.ACCENT_MINT, false, delta -> runMcpTest());
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Gaya & panjang jawaban TV", v -> valStyle = v,
                GeminiTheme.FOCUS_BLUE, false, delta -> {
                    prefs.cycleAnswerStyle(delta);
                    refreshValues();
                });
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Auto-fallback saat sibuk", v -> valFallback = v,
                GeminiTheme.ACCENT_MINT, false, delta -> {
                    prefs.setAutoFallbackEnabled(!prefs.isAutoFallbackEnabled());
                    refreshValues();
                });
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Bacakan jawaban (TTS)", v -> valTts = v,
                GeminiTheme.INK_SOFT, false, delta -> {
                    prefs.setTtsEnabled(!prefs.isTtsEnabled());
                    refreshValues();
                });
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Kecepatan suara", v -> valTtsRate = v,
                GeminiTheme.INK_SOFT, false, delta -> {
                    prefs.cycleTtsRate(delta);
                    refreshValues();
                });
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Aksi TV lokal (YouTube / Al-Qur'an)", v -> valLocalActions = v,
                GeminiTheme.ACCENT_MINT, false, delta -> {
                    prefs.setLocalActionsEnabled(!prefs.isLocalActionsEnabled());
                    refreshValues();
                });
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Batas riwayat lokal", v -> valHistoryLimit = v,
                GeminiTheme.INK_SOFT, false, delta -> {
                    int lim = prefs.cycleHistoryLimit(delta);
                    historyStore.trimToLimit(lim);
                    refreshValues();
                });
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Batas harian lokal", v -> valDailyLimit = v,
                GeminiTheme.INK_SOFT, false, delta -> {
                    prefs.cycleDailyLimit(delta);
                    refreshValues();
                });
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Tombol pintasan remote", v -> valShortcut = v,
                GeminiTheme.FOCUS_BLUE, false, delta -> Toast.makeText(
                        this,
                        "Tekan singkat Xiaomi TV+ buka Overlay Suara; tahan untuk Layar Penuh.",
                        Toast.LENGTH_LONG).show());
        rows.addView(hairline(2, 2));

        addSettingRow(rows, "Hapus semua riwayat", v -> valClearHistory = v,
                GeminiTheme.ACCENT_ERROR, false, delta -> {
                    historyStore.clearAll();
                    refreshValues();
                    Toast.makeText(this, "Semua riwayat obrolan dihapus (0 KB).", Toast.LENGTH_SHORT).show();
                });

        scroll.addView(rows, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        return card;
    }

    private interface RowAction {
        void onStep(int delta);
    }

    private View addSettingRow(
            LinearLayout parent,
            String label,
            TextViewReceiver captureVal,
            int normalValueColor,
            boolean showArrows,
            RowAction action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setPadding(GeminiTheme.dp(this, 14), GeminiTheme.dp(this, 10),
                GeminiTheme.dp(this, 14), GeminiTheme.dp(this, 10));
        row.setBackground(GeminiTheme.focusablePillDrawable(
                this, 0x00000000, 0, GeminiTheme.FOCUS_BLUE, 14f));

        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        lbl.setTypeface(GeminiTheme.sansMedium());
        lbl.setTextColor(GeminiTheme.INK_PRIMARY);
        row.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView val = new TextView(this);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        val.setTypeface(GeminiTheme.monoRegular(this));
        val.setTextColor(normalValueColor);
        val.setTag(normalValueColor);
        row.addView(val);
        captureVal.accept(val);

        row.setOnFocusChangeListener((v, hasFocus) -> {
            lbl.setTextColor(hasFocus ? GeminiTheme.ON_FOCUS_NAVY : GeminiTheme.INK_PRIMARY);
            int baseColor = (Integer) val.getTag();
            val.setTextColor(hasFocus ? GeminiTheme.ON_FOCUS_NAVY : baseColor);
            if (showArrows) {
                val.setTypeface(hasFocus ? GeminiTheme.monoSemiBold(this) : GeminiTheme.monoRegular(this));
            }
        });

        row.setOnClickListener(v -> action.onStep(1));
        row.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    action.onStep(1);
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    action.onStep(-1);
                    return true;
                }
            }
            return false;
        });

        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private View buildFooter() {
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);

        TextView left = new TextView(this);
        left.setText("▲▼ Pilih   ·   ◀▶ Ubah   ·   OK Buka   ·   Kembali");
        left.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        left.setTextColor(GeminiTheme.INK_MUTED);
        footer.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView right = new TextView(this);
        right.setText("Perubahan langsung tersimpan lokal");
        right.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        right.setTextColor(GeminiTheme.INK_MUTED);
        footer.addView(right);

        return footer;
    }

    private View hairline(int topDp, int bottomDp) {
        View line = new View(this);
        line.setBackgroundColor(GeminiTheme.LINE_DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, GeminiTheme.dp(this, 1)));
        lp.topMargin = GeminiTheme.dp(this, topDp);
        lp.bottomMargin = GeminiTheme.dp(this, bottomDp);
        line.setLayoutParams(lp);
        return line;
    }

    private void refreshValues() {
        clockView.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        quotaBigNum.setText(prefs.formatQuotaRatio());
        quotaBar.setProgress(prefs.getDailyUsedCount(), prefs.getDailyLimit());
        statStorageVal.setText(ChatHistoryStore.formatStorageSize(historyStore.getStorageSizeBytes()));
        hmKeyMaskedText.setText("HashMicro: " + AppPrefs.maskApiKey(prefs.getHashmicroApiKey()));
        geminiKeyMaskedText.setText("Gemini:    " + AppPrefs.maskApiKey(prefs.getApiKey()));

        GeminiModels.ModelInfo model = GeminiModels.findById(prefs.getModelId());
        valModel.setText("◀ " + model.shortLabel + " (" + GeminiModels.providerBadge(model.id) + ") ▶");

        int dynCount = GeminiModels.getDynamicHashmicroModelIds().size();
        valSyncModels.setText(dynCount > 0 ? ("OK (" + dynCount + " model)  ›") : "Muat dari server  ›");
        valMcpEnabled.setText(prefs.isMcpToggleOn()
                ? (McpClient.isValidEndpointUrl(prefs.getMcpUrl()) ? "Aktif" : "Aktif (URL kosong)")
                : "Mati");
        valMcpUrl.setText(AppPrefs.formatShortMcpUrl(prefs.getMcpUrl()) + "  ›");
        valMcpToken.setText(prefs.getMcpToken().isEmpty() ? "Opsional  ›" : (AppPrefs.maskApiKey(prefs.getMcpToken()) + "  ›"));
        valMcpConfirm.setText("◀ " + AppPrefs.formatMcpConfirmLabel(prefs.getMcpConfirmMode()) + " ▶");
        valMcpTest.setText("Cek tools/list  ›");
        valStyle.setText("◀ " + AppPrefs.formatAnswerStyleLabel(prefs.getAnswerStyle()) + " ▶");
        valFallback.setText(prefs.isAutoFallbackEnabled() ? "Aktif (Otomatis)" : "Mati");
        valTts.setText(prefs.isTtsEnabled() ? "Otomatis" : "Manual");
        valTtsRate.setText(AppPrefs.formatTtsRateLabel(prefs.getTtsRate()));
        valLocalActions.setText(prefs.isLocalActionsEnabled() ? "Aktif" : "Mati");
        valHistoryLimit.setText(AppPrefs.formatHistoryLimitLabel(prefs.getHistoryLimit()));
        valDailyLimit.setText(AppPrefs.formatDailyLimitLabel(prefs.getDailyLimit()));
        valShortcut.setText(prefs.getShortcutLabel() + "  ›");
        int count = historyStore.loadAll().size();
        valClearHistory.setText(count == 0 ? "Kosong" : ("Hapus (" + count + ")"));
    }

    private void runHashmicroModelSyncOnly() {
        if (!prefs.hasHashmicroApiKey()) {
            Toast.makeText(this, "Isi Key HashMicro terlebih dahulu.", Toast.LENGTH_SHORT).show();
            return;
        }
        apiStatusFeedback.setText("Mengambil daftar model terbaru dari HashMicro Alt (/v1/models)...");
        apiStatusFeedback.setTextColor(GeminiTheme.FOCUS_BLUE);
        final String base = prefs.getHashmicroBaseUrl();
        final String key = prefs.getHashmicroApiKey();
        executor.execute(() -> {
            GeminiHttpClient.SyncModelsResult res = httpClient.syncHashmicroModels(base, key);
            mainHandler.post(() -> {
                if (res.ok && !res.modelIds.isEmpty()) {
                    prefs.saveDynamicHashmicroModels(res.modelIds);
                }
                apiStatusFeedback.setText(res.message);
                apiStatusFeedback.setTextColor(res.ok ? GeminiTheme.ACCENT_MINT : GeminiTheme.ACCENT_ERROR);
                refreshValues();
            });
        });
    }

    private void runApiConnectionAndSync() {
        if (!prefs.hasAnyApiKey()) {
            apiStatusFeedback.setText("Belum ada kunci API. Tekan Key HashMicro atau Key Gemini.");
            apiStatusFeedback.setTextColor(GeminiTheme.ACCENT_ERROR);
            return;
        }
        apiStatusFeedback.setText("Menguji koneksi HashMicro Alt & Google Gemini...");
        apiStatusFeedback.setTextColor(GeminiTheme.FOCUS_BLUE);
        final GeminiHttpClient.Credentials creds = new GeminiHttpClient.Credentials(
                prefs.getApiKey(), prefs.getHashmicroApiKey(), prefs.getHashmicroBaseUrl());
        executor.execute(() -> {
            if (!creds.hashmicroApiKey.isEmpty()) {
                GeminiHttpClient.SyncModelsResult sync = httpClient.syncHashmicroModels(
                        creds.hashmicroBaseUrl, creds.hashmicroApiKey);
                if (sync.ok && !sync.modelIds.isEmpty()) {
                    mainHandler.post(() -> prefs.saveDynamicHashmicroModels(sync.modelIds));
                }
            }
            GeminiHttpClient.TestResult res = httpClient.testConnections(creds);
            mainHandler.post(() -> {
                apiStatusFeedback.setText(res.message);
                apiStatusFeedback.setTextColor(res.ok ? GeminiTheme.ACCENT_MINT : GeminiTheme.ACCENT_ERROR);
                refreshValues();
            });
        });
    }

    private void runMcpTest() {
        String url = prefs.getMcpUrl();
        if (!McpClient.isValidEndpointUrl(url)) {
            apiStatusFeedback.setText("Masukkan MCP Server URL (diawali https://) terlebih dahulu.");
            apiStatusFeedback.setTextColor(GeminiTheme.ACCENT_ERROR);
            return;
        }
        apiStatusFeedback.setText("Menghubungi MCP Server (initialize + tools/list)...");
        apiStatusFeedback.setTextColor(GeminiTheme.FOCUS_BLUE);
        final String token = prefs.getMcpToken();
        executor.execute(() -> {
            McpClient.DiscoverResult res = httpClient.testMcpConnection(url, token);
            mainHandler.post(() -> {
                apiStatusFeedback.setText(res.message);
                apiStatusFeedback.setTextColor(res.ok ? GeminiTheme.ACCENT_MINT : GeminiTheme.ACCENT_ERROR);
                valMcpTest.setText(res.ok ? ("OK (" + res.tools.size() + " tool)  ›") : "Gagal  ›");
            });
        });
    }

    private void showEditMcpUrlDialog() {
        EditText input = new EditText(this);
        input.setHint("https://mcp.domainanda.com/mcp");
        input.setText(prefs.getMcpUrl());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setTextColor(GeminiTheme.INK_PRIMARY);
        input.setHintTextColor(GeminiTheme.INK_MUTED);
        input.setSingleLine(true);

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("MCP Server URL (Cloudflare Tunnel)")
                .setMessage("Masukkan endpoint HTTPS Streamable HTTP MCP server Anda. Bisa copy-paste lewat keyboard HP.")
                .setView(input)
                .setPositiveButton("Simpan", (d, w) -> {
                    String entered = McpClient.normalizeUrl(input.getText().toString());
                    if (!entered.isEmpty() && !McpClient.isValidEndpointUrl(entered)) {
                        Toast.makeText(this, "URL MCP wajib menggunakan https://", Toast.LENGTH_LONG).show();
                        return;
                    }
                    prefs.setMcpUrl(entered);
                    refreshValues();
                    if (!entered.isEmpty()) {
                        runMcpTest();
                    }
                })
                .setNeutralButton("Kosongkan", (d, w) -> {
                    prefs.setMcpUrl("");
                    refreshValues();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showEditMcpTokenDialog() {
        EditText input = new EditText(this);
        input.setHint("Tempel Bearer Token MCP (opsional)");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        input.setTextColor(GeminiTheme.INK_PRIMARY);
        input.setHintTextColor(GeminiTheme.INK_MUTED);
        input.setSingleLine(true);

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("MCP Bearer Token")
                .setMessage("Dikirim sebagai header Authorization: Bearer <token>. Disimpan privat di TV.")
                .setView(input)
                .setPositiveButton("Simpan", (d, w) -> {
                    prefs.setMcpToken(input.getText().toString().trim());
                    refreshValues();
                    if (McpClient.isValidEndpointUrl(prefs.getMcpUrl())) {
                        runMcpTest();
                    }
                })
                .setNeutralButton("Hapus Token", (d, w) -> {
                    prefs.setMcpToken("");
                    refreshValues();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showEditKeyDialog(boolean isHashmicro) {
        EditText input = new EditText(this);
        input.setHint(isHashmicro ? "Tempel kunci sk-..." : "Tempel kunci AQ.... atau AIza...");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        input.setTextColor(GeminiTheme.INK_PRIMARY);
        input.setHintTextColor(GeminiTheme.INK_MUTED);
        input.setSingleLine(true);

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(isHashmicro ? "Kunci API HashMicro Alt" : "Kunci API Google Gemini")
                .setMessage("Disimpan privat di TV. Bisa langsung copy-paste dari keyboard HP.")
                .setView(input)
                .setPositiveButton("Simpan", (d, w) -> {
                    String entered = input.getText().toString().trim();
                    if (entered.length() < 12) {
                        Toast.makeText(this, "Kunci API terlalu pendek.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (isHashmicro) {
                        prefs.setHashmicroApiKey(entered);
                    } else {
                        prefs.setApiKey(entered);
                    }
                    refreshValues();
                    runApiConnectionAndSync();
                })
                .setNegativeButton("Batal", null)
                .show();
    }
}
