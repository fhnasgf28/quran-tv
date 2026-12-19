package com.keluarga.timertv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.keluarga.timertv.core.TimerConfig;
import com.keluarga.timertv.core.TimerEngine;
import com.keluarga.timertv.core.TimerState;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Screen 04: Timer TV Dashboard (Braun / Dieter Rams x Apple tvOS Warm Obsidian Monochrome).
 * Left column: Giant tabular readout, 3dp meter, 3 inline hairline stats, Braun 7-day bar chart.
 * Right column: 8 hairline settings rows with solid Warm Alabaster (#ECEAE4) D-pad focus.
 */
public final class MainActivity extends Activity {
    private static final int[] SLEEP_OPTS = {0, 15, 30, 45, 60, 90, 120, 180};
    private static final int[] STAGE1_OPTS = {120, 150, 180, 0};
    private static final int[] STAGE2_OPTS = {180, 210, 240, 0};
    private static final int[] AUTO_STANDBY_OPTS = {0, 2, 3, 5, 10};
    private static final int[] DAILY_OPTS = {480, 600, 720, 0};
    private static final int[] WEEKEND_OPTS = {-1, 600, 720, 840, 0};
    private static final int[] SNOOZE_OPTS = {15, 30, 60};
    private static final int[][] NIGHT_OPTS = {{-1, 0}, {22, 0}, {22, 30}, {23, 0}, {23, 30}};

    private static final String[] DAY_NAMES_ID = {"Min", "Sen", "Sel", "Rab", "Kam", "Jum", "Sab"};

    private TimerPrefs prefs;
    private TimerConfig config;
    private TimerState state;

    private TextView tvClock;
    private View activeDot;
    private TextView tvActiveStatus;
    private TextView tvHeroTime;
    private TextView tvHeroQuota;
    private View meterTrack;
    private View meterFill;
    private TextView tvSessionVal;
    private TextView tvThermalVal;
    private TextView tvLastRestVal;
    private TextView tvChartAvg;
    private WeeklyChartView chartView;
    private Dialog activeDialog;

    private final SettingRowHolder[] rows = new SettingRowHolder[11];
    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            refreshData();
            clockHandler.postDelayed(this, 15_000L);
        }
    };

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshData();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TimerPalette.initFonts(this);
        prefs = new TimerPrefs(this);
        config = prefs.loadConfig();
        state = prefs.loadState();

        // Ensure background monitor service is always alive
        TimerMonitorService.start(this);
        buildUi();
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override
    protected void onResume() {
        super.onResume();
        TimerMonitorService.onOwnActivityResumed();
        refreshData();
        IntentFilter f = new IntentFilter(TimerMonitorService.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, f, RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, f);
        }
        clockHandler.removeCallbacks(clockTick);
        clockHandler.post(clockTick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        TimerMonitorService.onOwnActivityPaused();
        clockHandler.removeCallbacks(clockTick);
        try {
            unregisterReceiver(stateReceiver);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        activeDialog = null;
        super.onDestroy();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            showPreviewDialog();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(TimerPalette.CANVAS);
        int hPad = TimerPalette.dp(this, 44);
        root.setPadding(hPad, TimerPalette.dp(this, 26), hPad, TimerPalette.dp(this, 18));

        // === TOP BAR (pure typography, zero boxes) ===
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.bottomMargin = TimerPalette.dp(this, 12);
        topBar.setLayoutParams(tbLp);

        TextView tvBrand = new TextView(this);
        tvBrand.setText("Timer TV");
        tvBrand.setTextColor(TimerPalette.INK);
        tvBrand.setTypeface(TimerPalette.sansSemi(this));
        tvBrand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        topBar.addView(tvBrand);

        activeDot = new View(this);
        activeDot.setBackground(TimerPalette.box(TimerPalette.AMBER, Color.TRANSPARENT, 0, TimerPalette.dp(this, 3)));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                TimerPalette.dp(this, 5), TimerPalette.dp(this, 5));
        dotLp.leftMargin = TimerPalette.dp(this, 14);
        dotLp.rightMargin = TimerPalette.dp(this, 6);
        topBar.addView(activeDot, dotLp);

        tvActiveStatus = new TextView(this);
        tvActiveStatus.setText("Aktif");
        tvActiveStatus.setTextColor(TimerPalette.INK_SOFT);
        tvActiveStatus.setTypeface(TimerPalette.sans(this));
        tvActiveStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvActiveStatus.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(tvActiveStatus);

        tvClock = new TextView(this);
        tvClock.setTextColor(TimerPalette.INK);
        tvClock.setTypeface(TimerPalette.mono(this));
        tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        topBar.addView(tvClock);
        root.addView(topBar);
        root.addView(makeHorizontalHairline());

        // === ASYMMETRIC TWO-COLUMN BODY ===
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        bodyLp.topMargin = TimerPalette.dp(this, 18);
        bodyLp.bottomMargin = TimerPalette.dp(this, 12);
        body.setLayoutParams(bodyLp);

        // --- LEFT COLUMN: Instrument Readout + 7-Day Chart ---
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.92f));

        TextView lblToday = new TextView(this);
        lblToday.setText("Hari ini");
        lblToday.setTextColor(TimerPalette.INK_SOFT);
        lblToday.setTypeface(TimerPalette.sans(this));
        lblToday.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        left.addView(lblToday);

        LinearLayout heroRow = new LinearLayout(this);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setGravity(Gravity.BOTTOM);
        heroRow.setPadding(0, TimerPalette.dp(this, 2), 0, TimerPalette.dp(this, 10));

        tvHeroTime = new TextView(this);
        tvHeroTime.setTextColor(TimerPalette.INK);
        tvHeroTime.setTypeface(TimerPalette.monoSemi(this));
        tvHeroTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 46);
        tvHeroTime.setIncludeFontPadding(false);
        heroRow.addView(tvHeroTime);

        tvHeroQuota = new TextView(this);
        tvHeroQuota.setTextColor(TimerPalette.INK_MUTED);
        tvHeroQuota.setTypeface(TimerPalette.sans(this));
        tvHeroQuota.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        tvHeroQuota.setPadding(TimerPalette.dp(this, 10), 0, 0, TimerPalette.dp(this, 6));
        heroRow.addView(tvHeroQuota);
        left.addView(heroRow);

        // Razor-thin 3dp progress meter with amber limit tick
        FrameLayout meterWrap = new FrameLayout(this);
        LinearLayout.LayoutParams mwLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, TimerPalette.dp(this, 9));
        mwLp.bottomMargin = TimerPalette.dp(this, 18);
        meterWrap.setLayoutParams(mwLp);

        meterTrack = new View(this);
        meterTrack.setBackground(TimerPalette.box(TimerPalette.LINE, Color.TRANSPARENT, 0, TimerPalette.dp(this, 1.5f)));
        meterWrap.addView(meterTrack, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, TimerPalette.dp(this, 3), Gravity.CENTER_VERTICAL));

        meterFill = new View(this);
        meterFill.setBackground(TimerPalette.box(TimerPalette.INK, Color.TRANSPARENT, 0, TimerPalette.dp(this, 1.5f)));
        meterWrap.addView(meterFill, new FrameLayout.LayoutParams(
                TimerPalette.dp(this, 16), TimerPalette.dp(this, 3), Gravity.CENTER_VERTICAL));

        View limitTick = new View(this);
        limitTick.setBackgroundColor(TimerPalette.AMBER);
        meterWrap.addView(limitTick, new FrameLayout.LayoutParams(
                Math.max(2, TimerPalette.dp(this, 1)), TimerPalette.dp(this, 9), Gravity.END | Gravity.CENTER_VERTICAL));
        left.addView(meterWrap);

        // 3 inline hairline stats (zero boxes)
        left.addView(makeHorizontalHairline());
        LinearLayout statRow = new LinearLayout(this);
        statRow.setOrientation(LinearLayout.HORIZONTAL);
        statRow.setPadding(0, TimerPalette.dp(this, 12), 0, TimerPalette.dp(this, 12));

        tvSessionVal = addInlineStat(statRow, "Sesi aktif", TimerPalette.AMBER, true);
        statRow.addView(makeSmallVertDivider());
        tvThermalVal = addInlineStat(statRow, "Suhu chipset", TimerPalette.INK, false);
        statRow.addView(makeSmallVertDivider());
        tvLastRestVal = addInlineStat(statRow, "Jeda terakhir", TimerPalette.INK_SOFT, true);
        left.addView(statRow);
        left.addView(makeHorizontalHairline());

        // 7-day Braun chart
        LinearLayout chartHead = new LinearLayout(this);
        chartHead.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chLp.topMargin = TimerPalette.dp(this, 24);
        chLp.bottomMargin = TimerPalette.dp(this, 6);
        chartHead.setLayoutParams(chLp);

        TextView tvChTitle = new TextView(this);
        tvChTitle.setText("7 hari terakhir");
        tvChTitle.setTextColor(TimerPalette.INK_SOFT);
        tvChTitle.setTypeface(TimerPalette.sans(this));
        tvChTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvChTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        chartHead.addView(tvChTitle);

        tvChartAvg = new TextView(this);
        tvChartAvg.setTextColor(TimerPalette.INK_MUTED);
        tvChartAvg.setTypeface(TimerPalette.mono(this));
        tvChartAvg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        chartHead.addView(tvChartAvg);
        left.addView(chartHead);

        chartView = new WeeklyChartView(this);
        chartView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        left.addView(chartView);

        body.addView(left);

        // Center editorial vertical divider
        View centerDiv = new View(this);
        centerDiv.setBackgroundColor(TimerPalette.LINE);
        LinearLayout.LayoutParams cdLp = new LinearLayout.LayoutParams(
                Math.max(1, TimerPalette.dp(this, 0.75f)), ViewGroup.LayoutParams.MATCH_PARENT);
        cdLp.leftMargin = TimerPalette.dp(this, 28);
        cdLp.rightMargin = TimerPalette.dp(this, 28);
        body.addView(centerDiv, cdLp);

        // --- RIGHT COLUMN: Scrollable Hairline Settings Rows (Sleep Timer + Custom Steppers) ---
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.08f));

        TextView lblSet = new TextView(this);
        lblSet.setText("Sleep Timer & Pengaturan  (OK untuk angka custom)");
        lblSet.setTextColor(TimerPalette.INK_SOFT);
        lblSet.setTypeface(TimerPalette.sans(this));
        lblSet.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        lblSet.setPadding(TimerPalette.dp(this, 14), 0, 0, TimerPalette.dp(this, 8));
        right.addView(lblSet);

        ScrollView rightScroll = new ScrollView(this);
        rightScroll.setVerticalScrollBarEnabled(false);
        rightScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout rightList = new LinearLayout(this);
        rightList.setOrientation(LinearLayout.VERTICAL);

        rows[0] = addSettingRow(rightList, "Matikan otomatis", false, true,
                delta -> {
                    int rem = TimerEngine.sleepTimerRemainingMinutes(state, System.currentTimeMillis());
                    int next = cycleNearestInt(SLEEP_OPTS, rem, delta);
                    applySleepTimerMinutes(next);
                },
                () -> openDialog(CustomPickerDialogs.showSleepTimerEntry(this, state, makeSleepCallback())));

        rows[1] = addSettingRow(rightList, "Pengingat halus", false, false,
                delta -> {
                    config = config.withStage1(cycleNearestInt(STAGE1_OPTS, config.stage1Min, delta));
                    saveConfigAndRefresh();
                },
                () -> openDialog(CustomPickerDialogs.showCustomDurationDialog(
                        this, "Pengingat halus (Tahap 1)",
                        "Banner kecil di pojok atas tanpa mencuri fokus remote.",
                        config.stage1Min, 5, 720, true, false, val -> {
                            config = config.withStage1(val);
                            saveConfigAndRefresh();
                        })));

        rows[2] = addSettingRow(rightList, "Ajakan istirahat", false, false,
                delta -> {
                    config = config.withStage2(cycleNearestInt(STAGE2_OPTS, config.stage2Min, delta));
                    saveConfigAndRefresh();
                },
                () -> openDialog(CustomPickerDialogs.showCustomDurationDialog(
                        this, "Ajakan istirahat (Tahap 2)",
                        "Dialog sopan setelah durasi nonton nonstop tercapai.",
                        config.stage2Min, 15, 720, true, false, val -> {
                            config = config.withStage2(val);
                            saveConfigAndRefresh();
                        })));

        rows[3] = addSettingRow(rightList, "Auto-standby popup", false, false,
                delta -> {
                    config = config.withStage2AutoStandby(cycleNearestInt(AUTO_STANDBY_OPTS, config.stage2AutoStandbyMin, delta));
                    saveConfigAndRefresh();
                },
                () -> openDialog(CustomPickerDialogs.showCustomDurationDialog(
                        this, "Auto-standby popup istirahat",
                        "Matikan TV otomatis jika popup ajakan istirahat tidak direspon.",
                        config.stage2AutoStandbyMin, 1, 30, true, false, val -> {
                            config = config.withStage2AutoStandby(val);
                            saveConfigAndRefresh();
                        })));

        rows[4] = addSettingRow(rightList, "Batas harian", false, false,
                delta -> {
                    config = config.withDailyLimits(cycleNearestInt(DAILY_OPTS, config.dailyWeekdayMin, delta), config.dailyWeekendMin);
                    saveConfigAndRefresh();
                },
                () -> openDialog(CustomPickerDialogs.showCustomDurationDialog(
                        this, "Batas pemakaian harian",
                        "Total nyala layar dalam 1 hari (hari kerja).",
                        config.dailyWeekdayMin, 30, 1440, true, false, val -> {
                            config = config.withDailyLimits(val, config.dailyWeekendMin);
                            saveConfigAndRefresh();
                        })));

        rows[5] = addSettingRow(rightList, "Batas akhir pekan", false, false,
                delta -> {
                    config = config.withDailyLimits(config.dailyWeekdayMin, cycleNearestInt(WEEKEND_OPTS, config.dailyWeekendMin, delta));
                    saveConfigAndRefresh();
                },
                () -> openDialog(CustomPickerDialogs.showCustomDurationDialog(
                        this, "Batas akhir pekan (Sabtu & Minggu)",
                        "Atur batas khusus akhir pekan atau samakan dengan hari kerja.",
                        config.dailyWeekendMin, 30, 1440, true, true, val -> {
                            config = config.withDailyLimits(config.dailyWeekdayMin, val);
                            saveConfigAndRefresh();
                        })));

        rows[6] = addSettingRow(rightList, "Durasi tunda", false, false,
                delta -> {
                    config = config.withSnooze(cycleNearestInt(SNOOZE_OPTS, config.snoozeMin, delta));
                    saveConfigAndRefresh();
                },
                () -> openDialog(CustomPickerDialogs.showCustomDurationDialog(
                        this, "Durasi tunda (Snooze)",
                        "Jarak muncul ulang pengingat setelah tombol Tunda ditekan.",
                        config.snoozeMin, 5, 240, false, false, val -> {
                            config = config.withSnooze(val);
                            saveConfigAndRefresh();
                        })));

        rows[7] = addSettingRow(rightList, "Jam malam", false, false,
                delta -> {
                    int curIdx = findNightIndex(config.nightHour, config.nightMin);
                    int nextIdx = (curIdx + delta + NIGHT_OPTS.length) % NIGHT_OPTS.length;
                    config = config.withNightReminder(NIGHT_OPTS[nextIdx][0], NIGHT_OPTS[nextIdx][1]);
                    saveConfigAndRefresh();
                },
                () -> openDialog(CustomPickerDialogs.showCustomNightWindowDialog(
                        this, config, new CustomPickerDialogs.NightWindowCallback() {
                            @Override
                            public void onSave(int sh, int sm, int eh, int em, int nightSnooze) {
                                config = config.withNightWindow(sh, sm, eh, em, nightSnooze);
                                saveConfigAndRefresh();
                            }

                            @Override
                            public void onDisable() {
                                config = config.withNightReminder(-1, 0);
                                saveConfigAndRefresh();
                            }
                        })));

        rows[8] = addSettingRow(rightList, "Saat istirahat", false, false,
                delta -> {
                    config = config.withRestActionCooling(!config.restActionCooling);
                    saveConfigAndRefresh();
                },
                () -> {
                    config = config.withRestActionCooling(!config.restActionCooling);
                    saveConfigAndRefresh();
                });

        rows[9] = addSettingRow(rightList, "Jangan ganggu", true, false,
                delta -> showWhitelistDialog(),
                this::showWhitelistDialog);
        rows[9].container.setOnLongClickListener(v -> {
            showPreviewDialog();
            return true;
        });

        rows[10] = addSettingRow(rightList, "Matikan TV sekarang", true, false,
                delta -> triggerStandbyNow(),
                this::triggerStandbyNow);

        rightScroll.addView(rightList);
        right.addView(rightScroll);

        body.addView(right);
        root.addView(body);

        // === BOTTOM FOOTER ===
        root.addView(makeHorizontalHairline());
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(0, TimerPalette.dp(this, 10), 0, 0);

        TextView footL = new TextView(this);
        footL.setText("▲ ▼  Pilih     ·     ◀ ▶  Preset     ·     OK  Atur Custom     ·     Kembali");
        footL.setTextColor(TimerPalette.INK_MUTED);
        footL.setTypeface(TimerPalette.sans(this));
        footL.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        footL.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        footer.addView(footL);

        TextView footR = new TextView(this);
        footR.setText("Reset sesi otomatis setelah standby 15 menit");
        footR.setTextColor(TimerPalette.INK_MUTED);
        footR.setTypeface(TimerPalette.sans(this));
        footR.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        footer.addView(footR);
        root.addView(footer);

        setContentView(root);
        refreshData();
        rows[0].container.post(rows[0].container::requestFocus);
    }

    private interface RowStep {
        void step(int delta);
    }

    private static final class SettingRowHolder {
        View container;
        TextView label;
        TextView value;
        View hairline;
        boolean navOnly;
        boolean amberValue;
        String rawValue = "";

        void applyStyle(Context ctx, boolean focused) {
            label.setTextColor(focused ? TimerPalette.ON_INK : TimerPalette.INK);
            label.setTypeface(focused ? TimerPalette.sansSemi(ctx) : TimerPalette.sans(ctx));
            int idleValColor = amberValue ? TimerPalette.AMBER : TimerPalette.INK_SOFT;
            value.setTextColor(focused ? TimerPalette.ON_INK : idleValColor);
            value.setTypeface(focused ? TimerPalette.monoSemi(ctx) : (amberValue ? TimerPalette.monoSemi(ctx) : TimerPalette.mono(ctx)));
            if (navOnly) {
                value.setText(rawValue.isEmpty() ? "›" : (rawValue + "  ›"));
            } else {
                value.setText(focused ? "◀  " + rawValue + "  ▶" : rawValue);
            }
            hairline.setVisibility(focused ? View.INVISIBLE : View.VISIBLE);
        }
    }

    private SettingRowHolder addSettingRow(
            LinearLayout parent,
            String title,
            boolean navOnly,
            boolean highlightAmberWhenActive,
            RowStep onStep,
            Runnable onOk) {
        SettingRowHolder h = new SettingRowHolder();
        h.navOnly = navOnly;
        h.amberValue = highlightAmberWhenActive;

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setFocusable(true);
        wrap.setFocusableInTouchMode(true);
        wrap.setClickable(true);
        wrap.setBackground(TimerPalette.tvosRowBg(this, 5));
        wrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, TimerPalette.dp(this, 40)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(TimerPalette.dp(this, 14), 0, TimerPalette.dp(this, 14), 0);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView tvL = new TextView(this);
        tvL.setText(title);
        tvL.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvL.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvL);

        TextView tvV = new TextView(this);
        tvV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tvV.setGravity(Gravity.END);
        row.addView(tvV);
        wrap.addView(row);

        View line = new View(this);
        line.setBackgroundColor(TimerPalette.LINE);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, TimerPalette.dp(this, 0.75f)));
        llp.leftMargin = TimerPalette.dp(this, 14);
        llp.rightMargin = TimerPalette.dp(this, 14);
        wrap.addView(line, llp);

        h.container = wrap;
        h.label = tvL;
        h.value = tvV;
        h.hairline = line;

        wrap.setOnFocusChangeListener((v, hasFocus) -> h.applyStyle(this, hasFocus));
        wrap.setOnClickListener(v -> {
            if (onOk != null) onOk.run();
            else onStep.step(1);
        });
        wrap.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (!navOnly && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    onStep.step(1);
                    return true;
                }
                if (!navOnly && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    onStep.step(-1);
                    return true;
                }
            }
            return false;
        });

        parent.addView(wrap);
        return h;
    }

    private void openDialog(Dialog dlg) {
        if (activeDialog != null && activeDialog.isShowing() && activeDialog != dlg) {
            activeDialog.dismiss();
        }
        activeDialog = dlg;
    }

    private CustomPickerDialogs.SleepActionCallback makeSleepCallback() {
        return new CustomPickerDialogs.SleepActionCallback() {
            @Override
            public void onStartMinutes(int minutes) {
                applySleepTimerMinutes(minutes);
            }

            @Override
            public void onExtendMinutes(int addMinutes) {
                state = prefs.loadState();
                TimerEngine.extendSleepTimerMinutes(state, addMinutes, System.currentTimeMillis());
                prefs.saveState(state, true);
                notifySleepTimerService();
                refreshData();
            }

            @Override
            public void onCancelTimer() {
                applySleepTimerMinutes(0);
            }
        };
    }

    private void applySleepTimerMinutes(int minutes) {
        state = prefs.loadState();
        if (minutes <= 0) {
            TimerEngine.cancelSleepTimer(state);
        } else {
            TimerEngine.startSleepTimerMinutes(state, minutes, System.currentTimeMillis());
        }
        prefs.saveState(state, true);
        notifySleepTimerService();
        refreshData();
    }

    private void notifySleepTimerService() {
        Intent i = new Intent(this, TimerMonitorService.class);
        i.setAction(TimerMonitorService.ACTION_SLEEP_TIMER_UPDATED);
        TimerMonitorService.sendAction(this, i);
    }

    private void triggerStandbyNow() {
        Intent i = new Intent(this, TimerMonitorService.class);
        i.setAction(TimerMonitorService.ACTION_STANDBY_NOW);
        TimerMonitorService.sendAction(this, i);
    }

    private void saveConfigAndRefresh() {
        prefs.saveConfig(config);
        Intent i = new Intent(this, TimerMonitorService.class);
        i.setAction(TimerMonitorService.ACTION_STATE_CHANGED);
        TimerMonitorService.sendAction(this, i);
        refreshData();
    }

    private void refreshData() {
        config = prefs.loadConfig();
        state = prefs.loadState();
        TimerEngine.syncDay(state, TimerPrefs.todayKey());

        Calendar now = Calendar.getInstance();
        tvClock.setText(String.format(Locale.US, "%02d:%02d",
                now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE)));

        boolean overlayOk = Settings.canDrawOverlays(this);
        boolean usageOk = ForegroundAppDetector.hasUsagePermission(this);
        long nowMs = now.getTimeInMillis();
        int sleepRemMin = TimerEngine.sleepTimerRemainingMinutes(state, nowMs);

        activeDot.setBackground(TimerPalette.box(
                (overlayOk && usageOk) ? TimerPalette.AMBER : TimerPalette.ALERT,
                Color.TRANSPARENT, 0, TimerPalette.dp(this, 3)));
        if (!overlayOk) {
            tvActiveStatus.setText("Butuh izin overlay ADB");
        } else if (!usageOk) {
            tvActiveStatus.setText("Butuh izin Usage Stats ADB");
        } else if (sleepRemMin > 0) {
            tvActiveStatus.setText("Aktif  ·  Mati otomatis " + TimerEngine.formatHumanDuration(sleepRemMin) + " lagi");
            tvActiveStatus.setTextColor(TimerPalette.AMBER);
        } else {
            tvActiveStatus.setText("Aktif");
            tvActiveStatus.setTextColor(TimerPalette.INK_SOFT);
        }

        boolean weekend = TimerPrefs.isTodayWeekend();
        int dailyLim = TimerEngine.effectiveDailyLimitMin(config, weekend);

        tvHeroTime.setText(TimerEngine.formatHm(state.dailyMin));
        tvHeroQuota.setText(dailyLim > 0 ? "/ " + TimerEngine.formatHumanDuration(dailyLim) : "tanpa batas");

        meterTrack.post(() -> {
            int trackW = meterTrack.getWidth();
            if (trackW > 0) {
                float frac = dailyLim > 0 ? Math.min(1f, state.dailyMin / (float) dailyLim) : 0.15f;
                ViewGroup.LayoutParams flp = meterFill.getLayoutParams();
                flp.width = Math.max(TimerPalette.dp(this, 4), Math.round(trackW * frac));
                meterFill.setLayoutParams(flp);
                int fillCol = (dailyLim > 0 && state.dailyMin > dailyLim) ? TimerPalette.ALERT : TimerPalette.INK;
                meterFill.setBackground(TimerPalette.box(fillCol, Color.TRANSPARENT, 0, TimerPalette.dp(this, 1.5f)));
            }
        });

        tvSessionVal.setText(TimerEngine.formatHm(state.sessionMin));
        tvThermalVal.setText(TimerEngine.thermalLabelId(state.thermalStatus));
        tvThermalVal.setTextColor(state.thermalStatus >= TimerEngine.THERMAL_MODERATE
                ? TimerPalette.ALERT : TimerPalette.INK);
        tvLastRestVal.setText(state.lastRestDurationMin > 0 ? state.lastRestDurationMin + " mnt" : "—");

        // Build 7-day history array ending today
        String[] labels = new String[7];
        int[] mins = new int[7];
        int sumMin = 0;
        for (int i = 0; i < 7; i++) {
            Calendar day = (Calendar) now.clone();
            day.add(Calendar.DAY_OF_MONTH, -(6 - i));
            String key = TimerPrefs.formatDayKey(day);
            labels[i] = DAY_NAMES_ID[day.get(Calendar.DAY_OF_WEEK) - 1];
            int val = (i == 6) ? state.dailyMin : (state.historyByDay.containsKey(key) ? state.historyByDay.get(key) : 0);
            mins[i] = val;
            sumMin += val;
        }
        float avgH = (sumMin / 7f) / 60f;
        tvChartAvg.setText("Rata-rata " + String.format(Locale.US, "%.1f", avgH).replace('.', ',') + "j");
        chartView.setData(labels, mins, dailyLim);

        // Update 10 settings rows (Sleep Timer + Custom values)
        if (sleepRemMin > 0) {
            Calendar tCal = Calendar.getInstance();
            tCal.setTimeInMillis(state.sleepTimerTargetMs);
            String tClock = String.format(Locale.US, "%02d:%02d",
                    tCal.get(Calendar.HOUR_OF_DAY), tCal.get(Calendar.MINUTE));
            rows[0].rawValue = TimerEngine.formatHumanDuration(sleepRemMin) + " (" + tClock + ")";
            rows[0].amberValue = true;
        } else {
            rows[0].rawValue = "Mati";
            rows[0].amberValue = false;
        }
        rows[1].rawValue = formatDurationOption(config.stage1Min, "Mati");
        rows[2].rawValue = formatDurationOption(config.stage2Min, "Mati");
        rows[3].rawValue = formatDurationOption(config.stage2AutoStandbyMin, "Mati");
        rows[3].amberValue = config.stage2AutoStandbyMin > 0;
        rows[4].rawValue = formatDurationOption(config.dailyWeekdayMin, "Mati");
        rows[5].rawValue = config.dailyWeekendMin < 0 ? "Sama" : formatDurationOption(config.dailyWeekendMin, "Mati");
        rows[6].rawValue = TimerEngine.formatSnoozeLabel(config.snoozeMin);
        if (config.nightHour < 0) {
            rows[7].rawValue = "Mati";
        } else {
            String win = String.format(Locale.US, "%02d:%02d-%02d:%02d",
                    config.nightHour, config.nightMin, config.nightEndHour, config.nightEndMin);
            rows[7].rawValue = config.nightSnoozeMin > 0
                    ? (win + " · " + TimerEngine.formatHumanDuration(config.nightSnoozeMin))
                    : win;
        }
        rows[8].rawValue = config.restActionCooling ? "Layar gelap" : "Standby TV";
        rows[9].rawValue = formatWhitelistSummary(config.whitelistedPackages);
        rows[10].rawValue = "Standby 15 dtk";

        for (SettingRowHolder h : rows) {
            h.applyStyle(this, h.container.hasFocus());
        }
    }

    private String formatWhitelistSummary(Set<String> pkgs) {
        if (pkgs.isEmpty()) return "Tidak ada";
        if (pkgs.size() == 1 && pkgs.contains(TimerConfig.DEFAULT_WHITELIST_QURAN)) {
            return "Al-Qur'an TV";
        }
        if (pkgs.contains(TimerConfig.DEFAULT_WHITELIST_QURAN)) {
            return "Al-Qur'an +" + (pkgs.size() - 1);
        }
        return pkgs.size() + " aplikasi";
    }

    private static String formatDurationOption(int minutes, String zeroLabel) {
        if (minutes <= 0) return zeroLabel;
        return TimerEngine.formatHumanDuration(minutes);
    }

    private static int cycleNearestInt(int[] opts, int current, int delta) {
        int idx = 0;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < opts.length; i++) {
            if (opts[i] == current) {
                idx = i;
                break;
            }
            int d = Math.abs(opts[i] - current);
            if (d < bestDist) {
                bestDist = d;
                idx = i;
            }
        }
        return opts[(idx + delta + opts.length) % opts.length];
    }

    private static int findNightIndex(int h, int m) {
        for (int i = 0; i < NIGHT_OPTS.length; i++) {
            if (NIGHT_OPTS[i][0] == h && NIGHT_OPTS[i][1] == m) return i;
        }
        return 0;
    }

    private TextView addInlineStat(LinearLayout parent, String label, int valColor, boolean mono) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(TimerPalette.INK_MUTED);
        l.setTypeface(TimerPalette.sans(this));
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        col.addView(l);

        TextView v = new TextView(this);
        v.setTextColor(valColor);
        v.setTypeface(mono ? TimerPalette.monoSemi(this) : TimerPalette.sansSemi(this));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        v.setPadding(0, TimerPalette.dp(this, 3), 0, 0);
        col.addView(v);

        parent.addView(col);
        return v;
    }

    private View makeHorizontalHairline() {
        View v = new View(this);
        v.setBackgroundColor(TimerPalette.LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, TimerPalette.dp(this, 0.75f))));
        return v;
    }

    private View makeSmallVertDivider() {
        View v = new View(this);
        v.setBackgroundColor(TimerPalette.LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Math.max(1, TimerPalette.dp(this, 0.75f)), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.leftMargin = TimerPalette.dp(this, 10);
        lp.rightMargin = TimerPalette.dp(this, 12);
        v.setLayoutParams(lp);
        return v;
    }

    /** Clean modal to toggle which apps are excluded from Stage 1/2 popups ("Jangan ganggu"). */
    private void showWhitelistDialog() {
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        Dialog dlg = new Dialog(this);
        activeDialog = dlg;
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(TimerPalette.SCRIM);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(TimerPalette.box(
                TimerPalette.SURFACE, TimerPalette.HAIRLINE_LIGHT,
                Math.max(1, TimerPalette.dp(this, 0.75f)), TimerPalette.dp(this, 8)));
        int pad = TimerPalette.dp(this, 24);
        card.setPadding(pad, TimerPalette.dp(this, 20), pad, TimerPalette.dp(this, 18));
        card.setLayoutParams(new FrameLayout.LayoutParams(
                TimerPalette.dp(this, 420), TimerPalette.dp(this, 360), Gravity.CENTER));

        TextView title = new TextView(this);
        title.setText("Daftar Jangan Ganggu");
        title.setTextColor(TimerPalette.INK);
        title.setTypeface(TimerPalette.sansSemi(this));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        card.addView(title);

        boolean usageOk = ForegroundAppDetector.hasUsagePermission(this);
        TextView sub = new TextView(this);
        sub.setText(usageOk
                ? "Durasi tetap dihitung, popup istirahat tidak memotong aplikasi ini."
                : "Izin Usage Stats belum aktif. Pengecualian aplikasi belum berjalan.");
        sub.setTextColor(usageOk ? TimerPalette.INK_MUTED : TimerPalette.AMBER);
        sub.setTypeface(TimerPalette.sans(this));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        sub.setPadding(0, TimerPalette.dp(this, 3), 0, TimerPalette.dp(this, 12));
        card.addView(sub);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        Map<String, String> apps = queryTvApps();
        Set<String> currentSet = new HashSet<>(config.whitelistedPackages);
        View firstRow = null;

        for (Map.Entry<String, String> e : apps.entrySet()) {
            final String pkg = e.getKey();
            final String name = e.getValue();

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setFocusableInTouchMode(true);
            row.setClickable(true);
            row.setBackground(TimerPalette.tvosRowBg(this, 5));
            row.setPadding(TimerPalette.dp(this, 12), TimerPalette.dp(this, 10),
                    TimerPalette.dp(this, 12), TimerPalette.dp(this, 10));

            TextView tvN = new TextView(this);
            tvN.setText(name);
            tvN.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tvN.setTypeface(TimerPalette.sans(this));
            tvN.setTextColor(TimerPalette.INK);
            tvN.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(tvN);

            TextView tvS = new TextView(this);
            tvS.setText(currentSet.contains(pkg) ? "Aktif" : "Mati");
            tvS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tvS.setTypeface(TimerPalette.mono(this));
            tvS.setTextColor(currentSet.contains(pkg) ? TimerPalette.AMBER : TimerPalette.INK_MUTED);
            row.addView(tvS);

            row.setOnFocusChangeListener((v, hasFocus) -> {
                tvN.setTextColor(hasFocus ? TimerPalette.ON_INK : TimerPalette.INK);
                tvN.setTypeface(hasFocus ? TimerPalette.sansSemi(this) : TimerPalette.sans(this));
                boolean on = currentSet.contains(pkg);
                tvS.setTextColor(hasFocus ? TimerPalette.ON_INK : (on ? TimerPalette.AMBER : TimerPalette.INK_MUTED));
            });

            row.setOnClickListener(v -> {
                if (currentSet.contains(pkg)) {
                    currentSet.remove(pkg);
                } else {
                    currentSet.add(pkg);
                }
                config = config.withWhitelist(currentSet);
                saveConfigAndRefresh();
                boolean on = currentSet.contains(pkg);
                tvS.setText(on ? "Aktif" : "Mati");
                tvS.setTextColor(row.hasFocus() ? TimerPalette.ON_INK : (on ? TimerPalette.AMBER : TimerPalette.INK_MUTED));
            });

            list.addView(row);
            list.addView(makeHorizontalHairline());
            if (firstRow == null) firstRow = row;
        }
        sv.addView(list);
        card.addView(sv);

        TextView hint = new TextView(this);
        hint.setText("OK  Ubah     ·     Kembali  Tutup");
        hint.setTextColor(TimerPalette.INK_MUTED);
        hint.setTypeface(TimerPalette.sans(this));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, TimerPalette.dp(this, 10), 0, 0);
        card.addView(hint);

        scrim.addView(card);
        dlg.setContentView(scrim);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        dlg.show();
        if (firstRow != null) firstRow.post(firstRow::requestFocus);
    }

    private Map<String, String> queryTvApps() {
        Map<String, String> result = new LinkedHashMap<>();
        result.put(TimerConfig.DEFAULT_WHITELIST_QURAN, "Al-Qur'an TV");
        PackageManager pm = getPackageManager();
        Set<String> seen = new HashSet<>();
        seen.add(getPackageName());
        seen.add(TimerConfig.DEFAULT_WHITELIST_QURAN);
        List<String[]> sorted = new ArrayList<>();

        String[] categories = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (String cat : categories) {
            Intent q = new Intent(Intent.ACTION_MAIN);
            q.addCategory(cat);
            List<ResolveInfo> infos = pm.queryIntentActivities(q, 0);
            for (ResolveInfo ri : infos) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (seen.contains(pkg)) continue;
                seen.add(pkg);
                CharSequence lbl = ri.loadLabel(pm);
                sorted.add(new String[]{pkg, lbl != null ? lbl.toString() : pkg});
            }
        }
        Collections.sort(sorted, (a, b) -> a[1].compareToIgnoreCase(b[1]));
        for (String[] pair : sorted) {
            result.put(pair[0], pair[1]);
        }
        return result;
    }

    /** Optional developer/testing menu (press Menu key or hold OK on Jangan ganggu). */
    private void showPreviewDialog() {
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        Dialog dlg = new Dialog(this);
        activeDialog = dlg;
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(TimerPalette.SCRIM);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(TimerPalette.box(
                TimerPalette.SURFACE, TimerPalette.HAIRLINE_LIGHT,
                Math.max(1, TimerPalette.dp(this, 0.75f)), TimerPalette.dp(this, 8)));
        int pad = TimerPalette.dp(this, 24);
        card.setPadding(pad, TimerPalette.dp(this, 20), pad, TimerPalette.dp(this, 18));
        card.setLayoutParams(new FrameLayout.LayoutParams(
                TimerPalette.dp(this, 360), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView title = new TextView(this);
        title.setText("Uji Tampilan Timer TV");
        title.setTextColor(TimerPalette.INK);
        title.setTypeface(TimerPalette.sansSemi(this));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setPadding(0, 0, 0, TimerPalette.dp(this, 10));
        card.addView(title);

        String[] items = {
                "Pratinjau Banner 1 Menit Sleep Timer",
                "Pratinjau Banner Tahap 1",
                "Pratinjau Dialog Tahap 2",
                "Pratinjau Jam Malam (Auto-Standby)",
                "Pratinjau Peringatan Panas",
                "Buka Layar Gelap (Pixel Drift)"
        };
        View first = null;
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            TextView tv = new TextView(this);
            tv.setText(items[i]);
            tv.setTextColor(TimerPalette.INK);
            tv.setTypeface(TimerPalette.sans(this));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tv.setFocusable(true);
            tv.setFocusableInTouchMode(true);
            tv.setClickable(true);
            tv.setBackground(TimerPalette.tvosRowBg(this, 5));
            tv.setPadding(TimerPalette.dp(this, 12), TimerPalette.dp(this, 11),
                    TimerPalette.dp(this, 12), TimerPalette.dp(this, 11));
            tv.setOnFocusChangeListener((v, hasFocus) -> {
                tv.setTextColor(hasFocus ? TimerPalette.ON_INK : TimerPalette.INK);
                tv.setTypeface(hasFocus ? TimerPalette.sansSemi(this) : TimerPalette.sans(this));
            });
            tv.setOnClickListener(v -> {
                dlg.dismiss();
                if (idx == 5) {
                    startActivity(new Intent(this, CoolingScreenActivity.class));
                } else {
                    Intent svc = new Intent(this, TimerMonitorService.class);
                    svc.setAction(idx == 0 ? TimerMonitorService.ACTION_PREVIEW_SLEEP_WARN
                            : (idx == 1 ? TimerMonitorService.ACTION_PREVIEW_STAGE1
                            : (idx == 2 ? TimerMonitorService.ACTION_PREVIEW_STAGE2
                            : (idx == 3 ? TimerMonitorService.ACTION_PREVIEW_NIGHT
                            : TimerMonitorService.ACTION_PREVIEW_THERMAL))));
                    TimerMonitorService.sendAction(this, svc);
                }
            });
            card.addView(tv);
            card.addView(makeHorizontalHairline());
            if (first == null) first = tv;
        }

        scrim.addView(card);
        dlg.setContentView(scrim);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        dlg.show();
        if (first != null) first.post(first::requestFocus);
    }
}
