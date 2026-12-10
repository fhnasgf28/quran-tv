package com.keluarga.qurantv;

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

/**
 * Screen 08: Pengaturan Tampilan & Kecepatan Gulir Otomatis.
 * Supports D-pad Left/Right or OK on each row with instant live LPMQ preview.
 */
public final class SettingsDialog {
    public interface Listener {
        void onSettingsChanged();
    }

    public static void show(Activity activity, Prefs prefs, Listener listener) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        final Runnable[] rebuild = new Runnable[1];
        final int[] focusedRow = {0};

        FrameLayout backdrop = new FrameLayout(activity);
        backdrop.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        rebuild[0] = () -> {
            backdrop.removeAllViews();
            ThemePalette p = ThemePalette.of(prefs.isDarkMode());
            backdrop.setBackgroundColor(p.modalOverlay);

            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ThemePalette.box(p.modalCard, p.borderAccent, ThemePalette.dp(activity, 1), ThemePalette.dp(activity, 14)));
            int pad = ThemePalette.dp(activity, 20);
            card.setPadding(pad, ThemePalette.dp(activity, 14), pad, ThemePalette.dp(activity, 12));
            FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                    ThemePalette.dp(activity, 580), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
            card.setLayoutParams(cardLp);

            // Title & subtitle
            TextView title = new TextView(activity);
            title.setText("Pengaturan Tampilan & Gulir Otomatis");
            title.setTextColor(p.title);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            title.setTypeface(ThemePalette.interSemi(activity));
            card.addView(title);

            TextView sub = new TextView(activity);
            sub.setText("Tekan ◀ ▶ atau OK pada baris pilihan · perubahan langsung tersimpan");
            sub.setTextColor(p.muted);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            sub.setTypeface(ThemePalette.inter(activity));
            sub.setPadding(0, ThemePalette.dp(activity, 2), 0, ThemePalette.dp(activity, 10));
            card.addView(sub);

            // Live Arabic Preview box
            LinearLayout preview = new LinearLayout(activity);
            preview.setOrientation(LinearLayout.VERTICAL);
            preview.setBackground(ThemePalette.box(p.emeraldDeep, p.borderAccent, ThemePalette.dp(activity, 1), ThemePalette.dp(activity, 10)));
            preview.setPadding(ThemePalette.dp(activity, 16), ThemePalette.dp(activity, 10),
                    ThemePalette.dp(activity, 16), ThemePalette.dp(activity, 12));
            LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            prevLp.bottomMargin = ThemePalette.dp(activity, 10);
            preview.setLayoutParams(prevLp);

            TextView prevTag = new TextView(activity);
            prevTag.setText("Pratinjau · LPMQ " + prefs.getArabicSizePx() + " px · Gulir " + Prefs.speedLabel(prefs.getAutoScrollSpeed()));
            prevTag.setTextColor(p.gold);
            prevTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            prevTag.setTypeface(ThemePalette.interSemi(activity));
            preview.addView(prevTag);

            TextView prevAr = new TextView(activity);
            prevAr.setText("بِسْمِ اللّٰهِ الرَّحْمٰنِ الرَّحِيْمِ" + ThemePalette.endOfAyahRosette(1));
            prevAr.setTextColor(p.arabicActive);
            prevAr.setTypeface(ThemePalette.lpmq(activity));
            prevAr.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.min(34f, prefs.getArabicSizeSp() * 0.82f));
            prevAr.setTextDirection(View.TEXT_DIRECTION_RTL);
            prevAr.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            prevAr.setGravity(Gravity.RIGHT);
            prevAr.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            prevAr.setPadding(0, ThemePalette.dp(activity, 4), 0, ThemePalette.dp(activity, 4));
            preview.addView(prevAr);

            if (prefs.isShowLatin()) {
                TextView prevLat = new TextView(activity);
                prevLat.setText("Bismillāhir-raḥmānir-raḥīm");
                prevLat.setTextColor(p.latinActive);
                prevLat.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                prevLat.setTypeface(ThemePalette.inter(activity));
                preview.addView(prevLat);
            }

            if (prefs.isShowTranslation()) {
                TextView prevTr = new TextView(activity);
                prevTr.setText("Dengan nama Allah Yang Maha Pengasih lagi Maha Penyayang.");
                prevTr.setTextColor(p.body);
                prevTr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                prevTr.setTypeface(ThemePalette.inter(activity));
                prevTr.setPadding(0, ThemePalette.dp(activity, 2), 0, 0);
                preview.addView(prevTr);
            }
            card.addView(preview);

            // 5 Setting rows
            final View[] rows = new View[5];

            // Row 0: Auto-scroll default speed
            rows[0] = buildSettingRow(activity, p, "Kecepatan Gulir Default",
                    new String[]{"Lambat 0.6×", "Sedang 1.0×", "Cepat 1.5×"},
                    prefs.getAutoScrollSpeed(),
                    dir -> {
                        focusedRow[0] = 0;
                        int next = (prefs.getAutoScrollSpeed() + dir + 3) % 3;
                        prefs.setAutoScrollSpeed(next);
                        if (listener != null) listener.onSettingsChanged();
                        rebuild[0].run();
                    });
            card.addView(rows[0]);

            // Row 1: Arabic Font Size
            int sizeIdx = prefs.getArabicSizePx() == Prefs.SIZE_MEDIUM ? 0
                    : (prefs.getArabicSizePx() == Prefs.SIZE_XLARGE ? 2 : 1);
            rows[1] = buildSettingRow(activity, p, "Ukuran Huruf Arab",
                    new String[]{"Sedang 64", "Besar 76", "Ekstra 92"},
                    sizeIdx,
                    dir -> {
                        focusedRow[0] = 1;
                        int[] vals = {Prefs.SIZE_MEDIUM, Prefs.SIZE_LARGE, Prefs.SIZE_XLARGE};
                        int next = (sizeIdx + dir + 3) % 3;
                        prefs.setArabicSizePx(vals[next]);
                        if (listener != null) listener.onSettingsChanged();
                        rebuild[0].run();
                    });
            card.addView(rows[1]);

            // Row 2: Theme
            rows[2] = buildSettingRow(activity, p, "Tema Layar TV",
                    new String[]{"Gelap Zamrud", "Kertas Mushaf"},
                    prefs.isDarkMode() ? 0 : 1,
                    dir -> {
                        focusedRow[0] = 2;
                        prefs.setDarkMode(!prefs.isDarkMode());
                        if (listener != null) listener.onSettingsChanged();
                        rebuild[0].run();
                    });
            card.addView(rows[2]);

            // Row 3: Latin Transliteration
            rows[3] = buildSettingRow(activity, p, "Bacaan Latin (Transliterasi)",
                    new String[]{"Aktif", "Mati"},
                    prefs.isShowLatin() ? 0 : 1,
                    dir -> {
                        focusedRow[0] = 3;
                        prefs.setShowLatin(!prefs.isShowLatin());
                        if (listener != null) listener.onSettingsChanged();
                        rebuild[0].run();
                    });
            card.addView(rows[3]);

            // Row 4: Indonesian Translation
            rows[4] = buildSettingRow(activity, p, "Terjemahan Kemenag",
                    new String[]{"Aktif", "Mati"},
                    prefs.isShowTranslation() ? 0 : 1,
                    dir -> {
                        focusedRow[0] = 4;
                        prefs.setShowTranslation(!prefs.isShowTranslation());
                        if (listener != null) listener.onSettingsChanged();
                        rebuild[0].run();
                    });
            card.addView(rows[4]);

            // Footer hint
            TextView hint = new TextView(activity);
            hint.setText("◀ ▶  Ubah Pilihan     ·     ▲ ▼  Pindah Baris     ·     Kembali  Tutup");
            hint.setTextColor(p.muted);
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
            hint.setTypeface(ThemePalette.inter(activity));
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(0, ThemePalette.dp(activity, 10), 0, 0);
            card.addView(hint);

            backdrop.addView(card);
            int focusIdx = Math.max(0, Math.min(rows.length - 1, focusedRow[0]));
            rows[focusIdx].post(rows[focusIdx]::requestFocus);
        };

        rebuild[0].run();
        dialog.setContentView(backdrop);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        dialog.show();
    }

    private interface StepAction {
        void step(int delta);
    }

    private static View buildSettingRow(Activity ctx, ThemePalette p, String label,
                                        String[] options, int activeIdx, StepAction onStep) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        row.setClickable(true);
        row.setBackground(ThemePalette.focusableCard(ctx, p.surfaceSoft, p.border, p.surfaceFocus, p.accent, 10));
        row.setPadding(ThemePalette.dp(ctx, 14), ThemePalette.dp(ctx, 8),
                ThemePalette.dp(ctx, 14), ThemePalette.dp(ctx, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(ctx, 40));
        lp.bottomMargin = ThemePalette.dp(ctx, 6);
        row.setLayoutParams(lp);

        TextView tvLabel = new TextView(ctx);
        tvLabel.setText(label);
        tvLabel.setTextColor(p.title);
        tvLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tvLabel.setTypeface(ThemePalette.interSemi(ctx));
        tvLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvLabel);

        LinearLayout pills = new LinearLayout(ctx);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        pills.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < options.length; i++) {
            boolean active = (i == activeIdx);
            TextView pill = new TextView(ctx);
            pill.setText(options[i]);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            pill.setTypeface(ThemePalette.interSemi(ctx));
            pill.setGravity(Gravity.CENTER);
            pill.setTextColor(active ? p.accentTextOn : p.muted);
            pill.setBackground(ThemePalette.box(
                    active ? p.accent : p.surface,
                    active ? Color.TRANSPARENT : p.border,
                    active ? 0 : ThemePalette.dp(ctx, 1),
                    ThemePalette.dp(ctx, 14)));
            pill.setPadding(ThemePalette.dp(ctx, 12), ThemePalette.dp(ctx, 5),
                    ThemePalette.dp(ctx, 12), ThemePalette.dp(ctx, 5));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) plp.leftMargin = ThemePalette.dp(ctx, 6);
            pill.setLayoutParams(plp);
            pills.addView(pill);
        }
        row.addView(pills);

        row.setOnClickListener(v -> onStep.step(1));
        row.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    onStep.step(1);
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    onStep.step(-1);
                    return true;
                }
            }
            return false;
        });
        return row;
    }
}
