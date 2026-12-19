package com.keluarga.timertv;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.keluarga.timertv.core.TimerConfig;
import com.keluarga.timertv.core.TimerEngine;
import com.keluarga.timertv.core.TimerState;

import java.util.Calendar;
import java.util.Locale;

/**
 * Braun x Apple tvOS custom D-pad dialogs for Timer TV v1.3:
 * 1) Direct Sleep Timer (Duration custom stepper + Target Clock time + active quick actions).
 * 2) Custom Duration Stepper for every setting row (no longer locked to fixed presets).
 * 3) Custom Night Mode window (Start time, End time, and dedicated Night Snooze duration).
 */
public final class CustomPickerDialogs {

    public interface IntCallback {
        void onResult(int value);
    }

    public interface SleepActionCallback {
        void onStartMinutes(int minutes);
        void onExtendMinutes(int addMinutes);
        void onCancelTimer();
    }

    public interface NightWindowCallback {
        void onSave(int startHour, int startMin, int endHour, int endMin, int nightSnoozeMin);
        void onDisable();
    }

    private CustomPickerDialogs() {}

    /**
     * If Sleep Timer is already active, shows fast +15m / +30m / Ubah waktu / Batalkan menu.
     * Otherwise opens the full 2-mode Sleep Timer picker (Durasi vs Target Jam).
     */
    public static Dialog showSleepTimerEntry(
            Activity act,
            TimerState state,
            SleepActionCallback cb) {
        long now = System.currentTimeMillis();
        int remMin = TimerEngine.sleepTimerRemainingMinutes(state, now);
        if (remMin > 0) {
            return showActiveSleepQuickDialog(act, state, remMin, cb);
        }
        return showSleepTimerPicker(act, 45, cb);
    }

    private static Dialog showActiveSleepQuickDialog(
            Activity act,
            TimerState state,
            int remMin,
            SleepActionCallback cb) {
        Dialog dlg = createModal(act);
        LinearLayout card = makeCard(act, 400);

        addTag(act, card, "SLEEP TIMER AKTIF", TimerPalette.AMBER);

        Calendar targetCal = Calendar.getInstance();
        targetCal.setTimeInMillis(state.sleepTimerTargetMs);
        String targetClock = String.format(Locale.US, "%02d:%02d",
                targetCal.get(Calendar.HOUR_OF_DAY), targetCal.get(Calendar.MINUTE));

        TextView tvBig = new TextView(act);
        tvBig.setText(TimerEngine.formatHumanDuration(remMin) + " lagi");
        tvBig.setTextColor(TimerPalette.INK);
        tvBig.setTypeface(TimerPalette.monoSemi(act));
        tvBig.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        tvBig.setPadding(0, TimerPalette.dp(act, 6), 0, TimerPalette.dp(act, 2));
        card.addView(tvBig);

        TextView tvSub = new TextView(act);
        tvSub.setText("TV akan otomatis standby pada pukul " + targetClock + " (peringatan halus 1 menit sebelum mati).");
        tvSub.setTextColor(TimerPalette.INK_SOFT);
        tvSub.setTypeface(TimerPalette.sans(act));
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvSub.setPadding(0, 0, 0, TimerPalette.dp(act, 14));
        card.addView(tvSub);

        card.addView(makeHairline(act));

        View firstBtn = addActionRow(act, card, "+15 menit", TimerPalette.INK, () -> {
            dlg.dismiss();
            cb.onExtendMinutes(15);
        });
        addActionRow(act, card, "+30 menit", TimerPalette.INK, () -> {
            dlg.dismiss();
            cb.onExtendMinutes(30);
        });
        addActionRow(act, card, "Ubah waktu custom (durasi / jam target)", TimerPalette.INK, () -> {
            dlg.dismiss();
            showSleepTimerPicker(act, remMin, cb);
        });
        addActionRow(act, card, "Batalkan sleep timer", TimerPalette.ALERT, () -> {
            dlg.dismiss();
            cb.onCancelTimer();
        });

        addHint(act, card, "▲ ▼  Pilih     ·     OK  Konfirmasi     ·     Kembali  Tutup");
        attachAndShow(act, dlg, card, firstBtn);
        return dlg;
    }

    public static Dialog showSleepTimerPicker(Activity act, int initialMin, SleepActionCallback cb) {
        Dialog dlg = createModal(act);
        LinearLayout card = makeCard(act, 480);

        final boolean[] targetClockMode = {false};
        final int[] durationMin = {Math.max(5, Math.min(720, initialMin))};

        Calendar now = Calendar.getInstance();
        int initTargetTotal = ((now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE) + 60 + 14) / 15) * 15;
        initTargetTotal %= (24 * 60);
        final int[] targetClockMin = {initTargetTotal};

        addTag(act, card, "MATIKAN TV OTOMATIS (SLEEP TIMER)", TimerPalette.AMBER);

        // Mode toggle row: Mode Durasi vs Mode Target Jam
        LinearLayout modeRow = new LinearLayout(act);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrLp.topMargin = TimerPalette.dp(act, 10);
        mrLp.bottomMargin = TimerPalette.dp(act, 14);
        modeRow.setLayoutParams(mrLp);

        TextView tabDuration = makeCompactBtn(act, "Mode Durasi", TimerPalette.INK, 1f);
        View modeGap = new View(act);
        TextView tabClock = makeCompactBtn(act, "Mode Target Jam", TimerPalette.INK, 1f);
        modeRow.addView(tabDuration);
        modeRow.addView(modeGap, new LinearLayout.LayoutParams(TimerPalette.dp(act, 10), 1));
        modeRow.addView(tabClock);
        card.addView(modeRow);

        // Giant tabular value readout
        TextView tvValue = new TextView(act);
        tvValue.setTextColor(TimerPalette.INK);
        tvValue.setTypeface(TimerPalette.monoSemi(act));
        tvValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        tvValue.setGravity(Gravity.CENTER);
        card.addView(tvValue);

        TextView tvPreview = new TextView(act);
        tvPreview.setTextColor(TimerPalette.AMBER);
        tvPreview.setTypeface(TimerPalette.sans(act));
        tvPreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvPreview.setGravity(Gravity.CENTER);
        tvPreview.setPadding(0, TimerPalette.dp(act, 4), 0, TimerPalette.dp(act, 14));
        card.addView(tvPreview);

        // Custom stepper buttons row
        LinearLayout stepRow = new LinearLayout(act);
        stepRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.bottomMargin = TimerPalette.dp(act, 12);
        stepRow.setLayoutParams(srLp);

        final int[] deltas = {-60, -15, -5, 5, 15, 60};
        final String[] dLabels = {"-1j", "-15m", "-5m", "+5m", "+15m", "+1j"};
        final TextView[] stepBtns = new TextView[deltas.length];

        Runnable refreshReadout = () -> {
            Calendar cur = Calendar.getInstance();
            if (!targetClockMode[0]) {
                int m = durationMin[0];
                tvValue.setText(TimerEngine.formatHumanDuration(m));
                Calendar end = (Calendar) cur.clone();
                end.add(Calendar.MINUTE, m);
                String endStr = String.format(Locale.US, "%02d:%02d",
                        end.get(Calendar.HOUR_OF_DAY), end.get(Calendar.MINUTE));
                tvPreview.setText("TV standby otomatis pukul " + endStr + " (tanpa popup persetujuan)");
                tabDuration.setText("● Mode Durasi");
                tabClock.setText("Mode Target Jam");
            } else {
                int th = targetClockMin[0] / 60;
                int tm = targetClockMin[0] % 60;
                tvValue.setText(String.format(Locale.US, "%02d:%02d", th, tm));
                int diff = TimerEngine.minutesUntilTargetClock(
                        cur.get(Calendar.HOUR_OF_DAY), cur.get(Calendar.MINUTE), th, tm);
                if (diff > 720) {
                    tvPreview.setText(TimerEngine.formatHumanDuration(diff) + " dari sekarang (maksimal 12 jam)");
                } else {
                    tvPreview.setText("TV mati otomatis dalam " + TimerEngine.formatHumanDuration(diff));
                }
                tabDuration.setText("Mode Durasi");
                tabClock.setText("● Mode Target Jam");
            }
        };

        for (int i = 0; i < deltas.length; i++) {
            final int d = deltas[i];
            TextView b = makeCompactBtn(act, dLabels[i], TimerPalette.INK, 1f);
            LinearLayout.LayoutParams blp = (LinearLayout.LayoutParams) b.getLayoutParams();
            if (i > 0) blp.leftMargin = TimerPalette.dp(act, 6);
            b.setLayoutParams(blp);
            b.setOnClickListener(v -> {
                if (!targetClockMode[0]) {
                    durationMin[0] = Math.max(1, Math.min(720, durationMin[0] + d));
                } else {
                    targetClockMin[0] = (targetClockMin[0] + d + 24 * 60) % (24 * 60);
                }
                refreshReadout.run();
            });
            stepBtns[i] = b;
            stepRow.addView(b);
        }
        card.addView(stepRow);

        // Quick preset chips row (for duration mode)
        LinearLayout presetRow = new LinearLayout(act);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prLp.bottomMargin = TimerPalette.dp(act, 16);
        presetRow.setLayoutParams(prLp);

        int[] quickMins = {15, 30, 45, 60, 90, 120};
        String[] quickLbls = {"15m", "30m", "45m", "1j", "1,5j", "2j"};
        for (int i = 0; i < quickMins.length; i++) {
            final int qm = quickMins[i];
            TextView q = makeCompactBtn(act, quickLbls[i], TimerPalette.AMBER, 1f);
            LinearLayout.LayoutParams qlp = (LinearLayout.LayoutParams) q.getLayoutParams();
            if (i > 0) qlp.leftMargin = TimerPalette.dp(act, 6);
            q.setLayoutParams(qlp);
            q.setOnClickListener(v -> {
                targetClockMode[0] = false;
                durationMin[0] = qm;
                refreshReadout.run();
            });
            presetRow.addView(q);
        }
        card.addView(presetRow);

        tabDuration.setOnClickListener(v -> {
            targetClockMode[0] = false;
            refreshReadout.run();
        });
        tabClock.setOnClickListener(v -> {
            targetClockMode[0] = true;
            refreshReadout.run();
        });

        card.addView(makeHairline(act));

        // Bottom confirm / cancel row
        LinearLayout bottomRow = new LinearLayout(act);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btLp.topMargin = TimerPalette.dp(act, 14);
        bottomRow.setLayoutParams(btLp);

        TextView btnStart = makeCompactBtn(act, "Mulai Sleep Timer", TimerPalette.AMBER, 1.4f);
        btnStart.setOnClickListener(v -> {
            int minutesToRun;
            if (!targetClockMode[0]) {
                minutesToRun = durationMin[0];
            } else {
                Calendar cur = Calendar.getInstance();
                minutesToRun = Math.min(720, TimerEngine.minutesUntilTargetClock(
                        cur.get(Calendar.HOUR_OF_DAY), cur.get(Calendar.MINUTE),
                        targetClockMin[0] / 60, targetClockMin[0] % 60));
            }
            dlg.dismiss();
            cb.onStartMinutes(minutesToRun);
        });
        bottomRow.addView(btnStart);

        View gap = new View(act);
        bottomRow.addView(gap, new LinearLayout.LayoutParams(TimerPalette.dp(act, 10), 1));

        TextView btnCancel = makeCompactBtn(act, "Batal", TimerPalette.INK, 0.8f);
        btnCancel.setOnClickListener(v -> dlg.dismiss());
        bottomRow.addView(btnCancel);
        card.addView(bottomRow);

        addHint(act, card, "◀ ▶  Pilih tombol     ·     OK  Ubah / Mulai     ·     Kembali  Batal");
        refreshReadout.run();
        attachAndShow(act, dlg, card, btnStart);
        return dlg;
    }

    /**
     * Reusable custom duration stepper dialog for Pengingat halus, Ajakan istirahat,
     * Batas harian, Batas akhir pekan, and Durasi tunda.
     */
    public static Dialog showCustomDurationDialog(
            Activity act,
            String title,
            String subtitle,
            int initialVal,
            int minVal,
            int maxVal,
            boolean allowDisableZero,
            boolean allowSameAsWeekday,
            IntCallback cb) {
        Dialog dlg = createModal(act);
        LinearLayout card = makeCard(act, 460);

        final int[] current = {initialVal};
        if (current[0] < 0 && !allowSameAsWeekday) current[0] = minVal;
        if (current[0] == 0 && !allowDisableZero) current[0] = minVal;

        addTag(act, card, "ATUR NILAI CUSTOM", TimerPalette.AMBER);

        TextView tvTitle = new TextView(act);
        tvTitle.setText(title);
        tvTitle.setTextColor(TimerPalette.INK);
        tvTitle.setTypeface(TimerPalette.sansSemi(act));
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tvTitle.setPadding(0, TimerPalette.dp(act, 6), 0, TimerPalette.dp(act, 2));
        card.addView(tvTitle);

        TextView tvSub = new TextView(act);
        tvSub.setText(subtitle);
        tvSub.setTextColor(TimerPalette.INK_MUTED);
        tvSub.setTypeface(TimerPalette.sans(act));
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvSub.setPadding(0, 0, 0, TimerPalette.dp(act, 14));
        card.addView(tvSub);

        TextView tvBig = new TextView(act);
        tvBig.setTextColor(TimerPalette.INK);
        tvBig.setTypeface(TimerPalette.monoSemi(act));
        tvBig.setTextSize(TypedValue.COMPLEX_UNIT_SP, 38);
        tvBig.setGravity(Gravity.CENTER);
        tvBig.setPadding(0, TimerPalette.dp(act, 4), 0, TimerPalette.dp(act, 16));
        card.addView(tvBig);

        Runnable refresh = () -> {
            if (current[0] < 0) {
                tvBig.setText("Sama hari kerja");
                tvBig.setTextColor(TimerPalette.INK_SOFT);
            } else if (current[0] == 0) {
                tvBig.setText("Mati");
                tvBig.setTextColor(TimerPalette.INK_MUTED);
            } else {
                tvBig.setText(TimerEngine.formatHumanDuration(current[0]));
                tvBig.setTextColor(TimerPalette.INK);
            }
        };

        LinearLayout stepRow = new LinearLayout(act);
        stepRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.bottomMargin = TimerPalette.dp(act, 14);
        stepRow.setLayoutParams(srLp);

        int[] deltas = maxVal <= 60
                ? new int[]{-10, -5, -1, 1, 5, 10}
                : new int[]{-60, -15, -5, 5, 15, 60};
        String[] labels = maxVal <= 60
                ? new String[]{"-10m", "-5m", "-1m", "+1m", "+5m", "+10m"}
                : new String[]{"-1j", "-15m", "-5m", "+5m", "+15m", "+1j"};
        TextView focusFirst = null;
        for (int i = 0; i < deltas.length; i++) {
            final int d = deltas[i];
            TextView b = makeCompactBtn(act, labels[i], TimerPalette.INK, 1f);
            LinearLayout.LayoutParams blp = (LinearLayout.LayoutParams) b.getLayoutParams();
            if (i > 0) blp.leftMargin = TimerPalette.dp(act, 6);
            b.setLayoutParams(blp);
            b.setOnClickListener(v -> {
                int base = current[0] <= 0 ? minVal : current[0];
                int next = Math.max(minVal, Math.min(maxVal, base + d));
                current[0] = next;
                refresh.run();
            });
            if (i == 4) focusFirst = b; // +15m
            stepRow.addView(b);
        }
        card.addView(stepRow);

        if (allowDisableZero || allowSameAsWeekday) {
            LinearLayout optRow = new LinearLayout(act);
            optRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams orLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            orLp.bottomMargin = TimerPalette.dp(act, 14);
            optRow.setLayoutParams(orLp);

            if (allowSameAsWeekday) {
                TextView btnSame = makeCompactBtn(act, "Sama hari kerja", TimerPalette.INK, 1f);
                btnSame.setOnClickListener(v -> {
                    current[0] = -1;
                    refresh.run();
                });
                optRow.addView(btnSame);
            }
            if (allowDisableZero) {
                TextView btnOff = makeCompactBtn(act, "Matikan fitur ini", TimerPalette.ALERT, 1f);
                if (allowSameAsWeekday) {
                    LinearLayout.LayoutParams olp = (LinearLayout.LayoutParams) btnOff.getLayoutParams();
                    olp.leftMargin = TimerPalette.dp(act, 8);
                    btnOff.setLayoutParams(olp);
                }
                btnOff.setOnClickListener(v -> {
                    current[0] = 0;
                    refresh.run();
                });
                optRow.addView(btnOff);
            }
            card.addView(optRow);
        }

        card.addView(makeHairline(act));

        LinearLayout bottomRow = new LinearLayout(act);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btLp.topMargin = TimerPalette.dp(act, 14);
        bottomRow.setLayoutParams(btLp);

        TextView btnSave = makeCompactBtn(act, "Simpan", TimerPalette.AMBER, 1.3f);
        btnSave.setOnClickListener(v -> {
            dlg.dismiss();
            cb.onResult(current[0]);
        });
        bottomRow.addView(btnSave);

        View gap = new View(act);
        bottomRow.addView(gap, new LinearLayout.LayoutParams(TimerPalette.dp(act, 10), 1));

        TextView btnCancel = makeCompactBtn(act, "Batal", TimerPalette.INK, 0.8f);
        btnCancel.setOnClickListener(v -> dlg.dismiss());
        bottomRow.addView(btnCancel);
        card.addView(bottomRow);

        addHint(act, card, "OK  Ubah angka / Simpan     ·     Kembali  Batal");
        refresh.run();
        attachAndShow(act, dlg, card, focusFirst != null ? focusFirst : btnSave);
        return dlg;
    }

    /**
     * Custom Night Mode window picker: Start time (15m steps), End time (15m steps),
     * and optional dedicated Night Snooze duration (0 = same as daytime, or custom 5..120m).
     */
    public static Dialog showCustomNightWindowDialog(
            Activity act,
            TimerConfig cfg,
            NightWindowCallback cb) {
        Dialog dlg = createModal(act);
        LinearLayout card = makeCard(act, 470);

        final int[] startTotal = {cfg.nightHour < 0 ? (23 * 60 + 30) : (cfg.nightHour * 60 + cfg.nightMin)};
        final int[] endTotal = {cfg.nightEndHour * 60 + cfg.nightEndMin};
        final int[] nightSnooze = {cfg.nightSnoozeMin};

        addTag(act, card, "JAM MALAM CUSTOM (AUTO-STANDBY 2 MENIT)", TimerPalette.AMBER);

        TextView tvSub = new TextView(act);
        tvSub.setText("Geser ◀ ▶ pada baris di bawah untuk atur jam mulai, jam selesai, dan tunda khusus jam malam.");
        tvSub.setTextColor(TimerPalette.INK_MUTED);
        tvSub.setTypeface(TimerPalette.sans(act));
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvSub.setPadding(0, TimerPalette.dp(act, 6), 0, TimerPalette.dp(act, 12));
        card.addView(tvSub);

        card.addView(makeHairline(act));

        final TextView[] valViews = new TextView[3];
        Runnable refresh = () -> {
            valViews[0].setText(String.format(Locale.US, "◀  %02d:%02d  ▶", startTotal[0] / 60, startTotal[0] % 60));
            valViews[1].setText(String.format(Locale.US, "◀  %02d:%02d  ▶", endTotal[0] / 60, endTotal[0] % 60));
            String snLbl = nightSnooze[0] <= 0
                    ? "Sama (" + TimerEngine.formatSnoozeLabel(cfg.snoozeMin) + ")"
                    : TimerEngine.formatSnoozeLabel(nightSnooze[0]);
            valViews[2].setText("◀  " + snLbl + "  ▶");
        };

        View rowStart = addStepperRow(act, card, "Mulai jam malam", tv -> valViews[0] = tv, delta -> {
            startTotal[0] = (startTotal[0] + delta * 15 + 24 * 60) % (24 * 60);
            refresh.run();
        });
        addStepperRow(act, card, "Selesai jam malam", tv -> valViews[1] = tv, delta -> {
            endTotal[0] = (endTotal[0] + delta * 15 + 24 * 60) % (24 * 60);
            refresh.run();
        });
        addStepperRow(act, card, "Tunda khusus jam malam", tv -> valViews[2] = tv, delta -> {
            int cur = nightSnooze[0];
            if (cur <= 0) {
                nightSnooze[0] = delta > 0 ? 15 : 60;
            } else {
                int next = cur + delta * 5;
                if (next < 5) nightSnooze[0] = 0; // back to "Sama"
                else if (next > 120) nightSnooze[0] = 0;
                else nightSnooze[0] = next;
            }
            refresh.run();
        });

        LinearLayout bottomRow = new LinearLayout(act);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btLp.topMargin = TimerPalette.dp(act, 16);
        bottomRow.setLayoutParams(btLp);

        TextView btnSave = makeCompactBtn(act, "Simpan Jam Malam", TimerPalette.AMBER, 1.3f);
        btnSave.setOnClickListener(v -> {
            dlg.dismiss();
            cb.onSave(startTotal[0] / 60, startTotal[0] % 60,
                    endTotal[0] / 60, endTotal[0] % 60, nightSnooze[0]);
        });
        bottomRow.addView(btnSave);

        View gap = new View(act);
        bottomRow.addView(gap, new LinearLayout.LayoutParams(TimerPalette.dp(act, 10), 1));

        TextView btnOff = makeCompactBtn(act, "Matikan", TimerPalette.ALERT, 0.8f);
        btnOff.setOnClickListener(v -> {
            dlg.dismiss();
            cb.onDisable();
        });
        bottomRow.addView(btnOff);
        card.addView(bottomRow);

        addHint(act, card, "▲ ▼  Pilih baris     ·     ◀ ▶ / OK  Ubah nilai     ·     Kembali  Batal");
        refresh.run();
        attachAndShow(act, dlg, card, rowStart);
        return dlg;
    }

    private interface TextViewOut {
        void accept(TextView tv);
    }

    private interface StepListener {
        void onStep(int delta);
    }

    private static View addStepperRow(
            Activity act,
            LinearLayout parent,
            String label,
            TextViewOut valOut,
            StepListener listener) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        row.setClickable(true);
        row.setBackground(TimerPalette.tvosRowBg(act, 5));
        row.setPadding(TimerPalette.dp(act, 12), TimerPalette.dp(act, 11),
                TimerPalette.dp(act, 12), TimerPalette.dp(act, 11));

        TextView tvL = new TextView(act);
        tvL.setText(label);
        tvL.setTextColor(TimerPalette.INK);
        tvL.setTypeface(TimerPalette.sans(act));
        tvL.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvL.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvL);

        TextView tvV = new TextView(act);
        tvV.setTextColor(TimerPalette.AMBER);
        tvV.setTypeface(TimerPalette.monoSemi(act));
        tvV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        row.addView(tvV);
        valOut.accept(tvV);

        row.setOnFocusChangeListener((v, hasFocus) -> {
            tvL.setTextColor(hasFocus ? TimerPalette.ON_INK : TimerPalette.INK);
            tvL.setTypeface(hasFocus ? TimerPalette.sansSemi(act) : TimerPalette.sans(act));
            tvV.setTextColor(hasFocus ? TimerPalette.ON_INK : TimerPalette.AMBER);
        });
        row.setOnClickListener(v -> listener.onStep(1));
        row.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    listener.onStep(1);
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    listener.onStep(-1);
                    return true;
                }
            }
            return false;
        });

        parent.addView(row);
        parent.addView(makeHairline(act));
        return row;
    }

    private static View addActionRow(
            Activity act,
            LinearLayout parent,
            String label,
            int normalColor,
            Runnable onClick) {
        TextView tv = new TextView(act);
        tv.setText(label);
        tv.setTextColor(normalColor);
        tv.setTypeface(TimerPalette.sans(act));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setBackground(TimerPalette.tvosRowBg(act, 5));
        tv.setPadding(TimerPalette.dp(act, 12), TimerPalette.dp(act, 11),
                TimerPalette.dp(act, 12), TimerPalette.dp(act, 11));
        tv.setOnFocusChangeListener((v, hasFocus) -> {
            tv.setTextColor(hasFocus ? TimerPalette.ON_INK : normalColor);
            tv.setTypeface(hasFocus ? TimerPalette.sansSemi(act) : TimerPalette.sans(act));
        });
        tv.setOnClickListener(v -> onClick.run());
        parent.addView(tv);
        parent.addView(makeHairline(act));
        return tv;
    }

    private static TextView makeCompactBtn(Activity act, String label, int focusFill, float weight) {
        TextView b = new TextView(act);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        b.setClickable(true);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        b.setTypeface(TimerPalette.sans(act));
        b.setTextColor(TimerPalette.INK);
        b.setBackground(TimerPalette.tvosButtonBg(act, focusFill, 5));
        b.setLayoutParams(new LinearLayout.LayoutParams(0, TimerPalette.dp(act, 38), weight));
        b.setOnFocusChangeListener((v, hasFocus) -> {
            b.setTextColor(hasFocus ? TimerPalette.ON_INK : TimerPalette.INK);
            b.setTypeface(hasFocus ? TimerPalette.sansSemi(act) : TimerPalette.sans(act));
        });
        return b;
    }

    private static Dialog createModal(Activity act) {
        Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return dlg;
    }

    private static LinearLayout makeCard(Activity act, int widthDp) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(TimerPalette.box(
                TimerPalette.SURFACE, TimerPalette.HAIRLINE_LIGHT,
                Math.max(1, TimerPalette.dp(act, 0.75f)), TimerPalette.dp(act, 8)));
        int pad = TimerPalette.dp(act, 24);
        card.setPadding(pad, TimerPalette.dp(act, 20), pad, TimerPalette.dp(act, 18));
        card.setLayoutParams(new FrameLayout.LayoutParams(
                TimerPalette.dp(act, widthDp), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return card;
    }

    private static void addTag(Activity act, LinearLayout parent, String text, int color) {
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextColor(color);
        t.setTypeface(TimerPalette.monoSemi(act));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        parent.addView(t);
    }

    private static void addHint(Activity act, LinearLayout parent, String text) {
        TextView h = new TextView(act);
        h.setText(text);
        h.setTextColor(TimerPalette.INK_MUTED);
        h.setTypeface(TimerPalette.sans(act));
        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        h.setGravity(Gravity.CENTER);
        h.setPadding(0, TimerPalette.dp(act, 12), 0, 0);
        parent.addView(h);
    }

    private static View makeHairline(Activity act) {
        View v = new View(act);
        v.setBackgroundColor(TimerPalette.LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, TimerPalette.dp(act, 0.75f))));
        return v;
    }

    private static void attachAndShow(Activity act, Dialog dlg, LinearLayout card, View focusView) {
        FrameLayout scrim = new FrameLayout(act);
        scrim.setBackgroundColor(TimerPalette.SCRIM);
        scrim.addView(card);
        dlg.setContentView(scrim);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        dlg.show();
        if (focusView != null) focusView.post(focusView::requestFocus);
    }
}
