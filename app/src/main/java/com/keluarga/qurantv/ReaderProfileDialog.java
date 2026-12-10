package com.keluarga.qurantv;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.InputFilter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * Shared TV-friendly modal dialog for multi-reader Last Read profiles:
 * - Open mode: "Lanjutkan Bacaan Siapa?" (MainActivity & SurahListActivity)
 * - Save mode: "Simpan Terakhir Baca untuk Siapa?" (ReaderActivity OK menu)
 * Includes 1-click presets ("Anak", "Keluarga", "Kakek", "Nenek") + custom name input (max 5).
 */
public final class ReaderProfileDialog {
    public interface OnProfilePicked {
        void onPicked(ReaderProfileLogic.Profile profile);
    }

    private ReaderProfileDialog() {}

    public static Dialog showOpenPicker(Activity activity, Prefs prefs, OnProfilePicked callback) {
        return showInternal(activity, prefs, false, 0, 0, null, callback);
    }

    public static Dialog showSavePicker(Activity activity, Prefs prefs, int surah, int ayah,
                                        String preferredProfileId, OnProfilePicked callback) {
        return showInternal(activity, prefs, true, surah, ayah, preferredProfileId, callback);
    }

    private static Dialog showInternal(Activity activity, Prefs prefs, boolean saveMode,
                                       int saveSurah, int saveAyah, String preferredProfileId,
                                       OnProfilePicked callback) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        FrameLayout backdrop = new FrameLayout(activity);
        backdrop.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            backdrop.removeAllViews();
            ThemePalette p = ThemePalette.of(prefs.isDarkMode());
            backdrop.setBackgroundColor(p.modalOverlay);

            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ThemePalette.box(
                    p.modalCard, p.borderAccent, ThemePalette.dp(activity, 1), ThemePalette.dp(activity, 14)));
            int pad = ThemePalette.dp(activity, 20);
            card.setPadding(pad, ThemePalette.dp(activity, 16), pad, ThemePalette.dp(activity, 14));
            card.setLayoutParams(new FrameLayout.LayoutParams(
                    ThemePalette.dp(activity, 540), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

            TextView tag = new TextView(activity);
            if (saveMode) {
                QuranRepo.SurahMeta sm = QuranRepo.getSurah(activity, saveSurah);
                int juz = QuranRepo.getJuzFor(activity, saveSurah, saveAyah);
                tag.setText("QS. " + sm.number + " · " + sm.latin.toUpperCase(Locale.ROOT)
                        + "  ·  AYAT " + saveAyah + "  ·  JUZ " + juz);
            } else {
                tag.setText("TERAKHIR BACA KELUARGA");
            }
            tag.setTextColor(p.gold);
            tag.setTypeface(ThemePalette.interSemi(activity));
            tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            card.addView(tag);

            TextView title = new TextView(activity);
            title.setText(saveMode ? "Simpan Terakhir Baca untuk Siapa?" : "Lanjutkan Bacaan Siapa?");
            title.setTextColor(p.title);
            title.setTypeface(ThemePalette.interSemi(activity));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            title.setPadding(0, ThemePalette.dp(activity, 2), 0, ThemePalette.dp(activity, 2));
            card.addView(title);

            TextView sub = new TextView(activity);
            sub.setText(saveMode
                    ? "Pilih nama pembaca. Posisi bacaan anggota keluarga lain tetap aman."
                    : "Pilih nama pembaca untuk langsung kembali ke ayat terakhirnya.");
            sub.setTextColor(p.muted);
            sub.setTypeface(ThemePalette.inter(activity));
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            sub.setPadding(0, 0, 0, ThemePalette.dp(activity, 12));
            card.addView(sub);

            List<ReaderProfileLogic.Profile> profiles = prefs.getProfiles();
            ReaderProfileLogic.Profile recent = ReaderProfileLogic.mostRecentSaved(profiles);
            String focusId;
            if (saveMode && preferredProfileId != null && !preferredProfileId.isEmpty()) {
                focusId = preferredProfileId;
            } else if (recent != null) {
                focusId = recent.id;
            } else {
                focusId = prefs.getActiveProfileId();
            }

            ScrollView sv = new ScrollView(activity);
            sv.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout listWrap = new LinearLayout(activity);
            listWrap.setOrientation(LinearLayout.VERTICAL);

            View focusTarget = null;
            View firstRow = null;
            for (ReaderProfileLogic.Profile prof : profiles) {
                View row = buildProfileRow(activity, p, prof, saveMode,
                        v -> {
                            if (saveMode) {
                                prefs.saveLastReadForProfile(prof.id, saveSurah, saveAyah);
                                ReaderProfileLogic.Profile updated = prefs.getProfile(prof.id);
                                dialog.dismiss();
                                if (callback != null && updated != null) {
                                    callback.onPicked(updated);
                                }
                            } else {
                                prefs.setActiveProfileId(prof.id);
                                dialog.dismiss();
                                if (callback != null) {
                                    callback.onPicked(prof);
                                }
                            }
                        },
                        v -> {
                            if (!prof.removable) {
                                Toast.makeText(activity,
                                        "Profil bawaan " + prof.name + " tidak dapat dihapus",
                                        Toast.LENGTH_SHORT).show();
                                return true;
                            }
                            prefs.removeProfile(prof.id);
                            Toast.makeText(activity, "Profil " + prof.name + " dihapus", Toast.LENGTH_SHORT).show();
                            rebuild[0].run();
                            return true;
                        });
                listWrap.addView(row);
                if (firstRow == null) firstRow = row;
                if (prof.id.equals(focusId)) focusTarget = row;
            }

            if (profiles.size() < ReaderProfileLogic.MAX_PROFILES) {
                View addRow = buildAddProfileRow(activity, p, saveMode, v -> showAddNameDialog(
                        activity, prefs, newProfile -> {
                            if (saveMode) {
                                prefs.saveLastReadForProfile(newProfile.id, saveSurah, saveAyah);
                                ReaderProfileLogic.Profile updated = prefs.getProfile(newProfile.id);
                                dialog.dismiss();
                                if (callback != null && updated != null) {
                                    callback.onPicked(updated);
                                }
                            } else {
                                rebuild[0].run();
                            }
                        }));
                listWrap.addView(addRow);
            }

            sv.addView(listWrap);
            card.addView(sv);

            TextView hint = new TextView(activity);
            hint.setText("▲ ▼  Pilih Pembaca     ·     OK  "
                    + (saveMode ? "Simpan" : "Lanjutkan")
                    + "     ·     Tahan OK  Hapus Profil Tambahan     ·     Kembali");
            hint.setTextColor(p.muted);
            hint.setTypeface(ThemePalette.inter(activity));
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(0, ThemePalette.dp(activity, 10), 0, 0);
            card.addView(hint);

            backdrop.addView(card);
            View toFocus = focusTarget != null ? focusTarget : firstRow;
            if (toFocus != null) toFocus.post(toFocus::requestFocus);
        };

        rebuild[0].run();
        dialog.setContentView(backdrop);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        dialog.show();
        return dialog;
    }

    private static View buildProfileRow(Activity ctx, ThemePalette p, ReaderProfileLogic.Profile prof,
                                        boolean saveMode, View.OnClickListener onClick,
                                        View.OnLongClickListener onLongClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        row.setClickable(true);
        row.setBackground(ThemePalette.focusableCard(ctx, p.surfaceSoft, p.border, p.surfaceFocus, p.accent, 10));
        row.setPadding(ThemePalette.dp(ctx, 10), ThemePalette.dp(ctx, 9),
                ThemePalette.dp(ctx, 14), ThemePalette.dp(ctx, 9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ThemePalette.dp(ctx, 7);
        row.setLayoutParams(lp);

        View bar = new View(ctx);
        bar.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(ctx, 2)));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ThemePalette.dp(ctx, 4), ThemePalette.dp(ctx, 34));
        barLp.rightMargin = ThemePalette.dp(ctx, 10);
        bar.setLayoutParams(barLp);
        bar.setVisibility(View.INVISIBLE);
        row.addView(bar);

        TextView avatar = new TextView(ctx);
        avatar.setText(prof.initial());
        avatar.setTextColor(prof.hasPosition ? p.gold : p.muted);
        avatar.setTypeface(ThemePalette.interSemi(ctx));
        avatar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(ThemePalette.box(p.badgeBg, p.badgeBorder, ThemePalette.dp(ctx, 1), ThemePalette.dp(ctx, 10)));
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(ThemePalette.dp(ctx, 34), ThemePalette.dp(ctx, 34));
        avLp.rightMargin = ThemePalette.dp(ctx, 12);
        avatar.setLayoutParams(avLp);
        row.addView(avatar);

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvName = new TextView(ctx);
        tvName.setText(prof.name);
        tvName.setTextColor(p.title);
        tvName.setTypeface(ThemePalette.interSemi(ctx));
        tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        col.addView(tvName);

        TextView tvPos = new TextView(ctx);
        if (prof.hasPosition) {
            QuranRepo.SurahMeta sm = QuranRepo.getSurah(ctx, prof.surah);
            int juz = QuranRepo.getJuzFor(ctx, prof.surah, prof.ayah);
            String prefix = saveMode ? "Saat ini: " : "";
            tvPos.setText(prefix + "QS. " + sm.number + " · " + sm.latin + " · Ayat " + prof.ayah + " (Juz " + juz + ")");
            tvPos.setTextColor(saveMode ? p.muted : p.gold);
        } else {
            tvPos.setText(saveMode ? "Belum ada posisi tersimpan" : "Belum disimpan · Mulai Al-Fatihah Ayat 1");
            tvPos.setTextColor(p.muted);
        }
        tvPos.setTypeface(ThemePalette.inter(ctx));
        tvPos.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvPos.setSingleLine(true);
        col.addView(tvPos);
        row.addView(col);

        TextView pill = new TextView(ctx);
        pill.setText(saveMode ? "Simpan" : (prof.hasPosition ? "Lanjut →" : "Mulai →"));
        pill.setTextColor(p.accent);
        pill.setTypeface(ThemePalette.interSemi(ctx));
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        pill.setBackground(ThemePalette.box(p.badgeBg, p.borderAccent, ThemePalette.dp(ctx, 1), ThemePalette.dp(ctx, 12)));
        pill.setPadding(ThemePalette.dp(ctx, 12), ThemePalette.dp(ctx, 5),
                ThemePalette.dp(ctx, 12), ThemePalette.dp(ctx, 5));
        row.addView(pill);

        row.setOnFocusChangeListener((v, hasFocus) -> {
            bar.setVisibility(hasFocus ? View.VISIBLE : View.INVISIBLE);
            if (hasFocus) {
                avatar.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(ctx, 10)));
                avatar.setTextColor(p.accentTextOn);
                pill.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(ctx, 12)));
                pill.setTextColor(p.accentTextOn);
            } else {
                avatar.setBackground(ThemePalette.box(p.badgeBg, p.badgeBorder, ThemePalette.dp(ctx, 1), ThemePalette.dp(ctx, 10)));
                avatar.setTextColor(prof.hasPosition ? p.gold : p.muted);
                pill.setBackground(ThemePalette.box(p.badgeBg, p.borderAccent, ThemePalette.dp(ctx, 1), ThemePalette.dp(ctx, 12)));
                pill.setTextColor(p.accent);
            }
        });
        row.setOnClickListener(onClick);
        row.setOnLongClickListener(onLongClick);
        return row;
    }

    private static View buildAddProfileRow(Activity ctx, ThemePalette p, boolean saveMode,
                                           View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        row.setClickable(true);
        row.setBackground(ThemePalette.focusableCard(ctx, p.emeraldDeep, p.borderAccent, p.surfaceFocus, p.accent, 10));
        row.setPadding(ThemePalette.dp(ctx, 14), ThemePalette.dp(ctx, 9),
                ThemePalette.dp(ctx, 14), ThemePalette.dp(ctx, 9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ThemePalette.dp(ctx, 2);
        row.setLayoutParams(lp);

        TextView tv = new TextView(ctx);
        tv.setText(saveMode ? "+ Tambah Pembaca Baru & Simpan di Sini" : "+ Tambah Pembaca Baru");
        tv.setTextColor(p.accent);
        tv.setTypeface(ThemePalette.interSemi(ctx));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tv);

        TextView cap = new TextView(ctx);
        cap.setText("Maks. " + ReaderProfileLogic.MAX_PROFILES);
        cap.setTextColor(p.muted);
        cap.setTypeface(ThemePalette.inter(ctx));
        cap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        row.addView(cap);

        row.setOnClickListener(onClick);
        return row;
    }

    /** Sub-modal to add a custom reader via 1-click family chips or custom TV keyboard input. */
    private static void showAddNameDialog(Activity ctx, Prefs prefs, OnProfilePicked onCreated) {
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());
        Dialog dlg = new Dialog(ctx);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setCancelable(true);

        FrameLayout backdrop = new FrameLayout(ctx);
        backdrop.setBackgroundColor(p.modalOverlay);

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ThemePalette.box(
                p.modalCard, p.borderAccent, ThemePalette.dp(ctx, 1), ThemePalette.dp(ctx, 14)));
        int pad = ThemePalette.dp(ctx, 22);
        card.setPadding(pad, ThemePalette.dp(ctx, 18), pad, ThemePalette.dp(ctx, 16));
        card.setLayoutParams(new FrameLayout.LayoutParams(
                ThemePalette.dp(ctx, 480), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView title = new TextView(ctx);
        title.setText("Tambah Pembaca Baru");
        title.setTextColor(p.title);
        title.setTypeface(ThemePalette.interSemi(ctx));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        card.addView(title);

        TextView sub = new TextView(ctx);
        sub.setText("Pilih nama cepat di bawah atau ketik nama sendiri:");
        sub.setTextColor(p.muted);
        sub.setTypeface(ThemePalette.inter(ctx));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        sub.setPadding(0, ThemePalette.dp(ctx, 2), 0, ThemePalette.dp(ctx, 10));
        card.addView(sub);

        // Quick 1-click chips so parents/family don't even need the TV keyboard
        LinearLayout chipRow = new LinearLayout(ctx);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crLp.bottomMargin = ThemePalette.dp(ctx, 12);
        chipRow.setLayoutParams(crLp);

        String[] presets = {"Anak", "Keluarga", "Kakek", "Nenek"};
        View firstChip = null;
        for (int i = 0; i < presets.length; i++) {
            final String presetName = presets[i];
            TextView chip = new TextView(ctx);
            chip.setText(presetName);
            chip.setTextColor(p.title);
            chip.setTypeface(ThemePalette.interSemi(ctx));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setGravity(Gravity.CENTER);
            chip.setFocusable(true);
            chip.setFocusableInTouchMode(true);
            chip.setClickable(true);
            chip.setBackground(ThemePalette.focusablePill(ctx, p.surfaceSoft, p.border, p.surfaceFocus, p.accent));
            chip.setPadding(ThemePalette.dp(ctx, 14), ThemePalette.dp(ctx, 7),
                    ThemePalette.dp(ctx, 14), ThemePalette.dp(ctx, 7));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) clp.leftMargin = ThemePalette.dp(ctx, 8);
            chip.setLayoutParams(clp);
            chip.setOnClickListener(v -> {
                ReaderProfileLogic.Profile created = prefs.addProfile(presetName);
                if (created == null) {
                    Toast.makeText(ctx, "Nama \"" + presetName + "\" sudah ada atau batas 5 tercapai",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                dlg.dismiss();
                if (onCreated != null) onCreated.onPicked(created);
            });
            chipRow.addView(chip);
            if (firstChip == null) firstChip = chip;
        }
        card.addView(chipRow);

        EditText input = new EditText(ctx);
        input.setHint("Atau ketik nama lain (misal: Farhan, Adik)...");
        input.setHintTextColor(p.muted);
        input.setTextColor(p.title);
        input.setTypeface(ThemePalette.inter(ctx));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ReaderProfileLogic.MAX_NAME_LEN)});
        input.setBackground(ThemePalette.focusableCard(ctx, p.surfaceSoft, p.border, p.surfaceFocus, p.accent, 10));
        input.setPadding(ThemePalette.dp(ctx, 14), ThemePalette.dp(ctx, 9),
                ThemePalette.dp(ctx, 14), ThemePalette.dp(ctx, 9));
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inLp.bottomMargin = ThemePalette.dp(ctx, 12);
        input.setLayoutParams(inLp);
        card.addView(input);

        TextView btnSave = new TextView(ctx);
        btnSave.setText("Simpan Nama");
        btnSave.setTextColor(p.accentTextOn);
        btnSave.setTypeface(ThemePalette.interSemi(ctx));
        btnSave.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btnSave.setGravity(Gravity.CENTER);
        btnSave.setFocusable(true);
        btnSave.setFocusableInTouchMode(true);
        btnSave.setClickable(true);
        btnSave.setBackground(ThemePalette.focusablePill(ctx, p.accent, Color.TRANSPARENT, p.surfaceFocus, p.accent));
        btnSave.setPadding(ThemePalette.dp(ctx, 16), ThemePalette.dp(ctx, 9),
                ThemePalette.dp(ctx, 16), ThemePalette.dp(ctx, 9));
        btnSave.setOnFocusChangeListener((v, hasFocus) ->
                btnSave.setTextColor(hasFocus ? p.accent : p.accentTextOn));
        btnSave.setOnClickListener(v -> {
            String raw = input.getText() != null ? input.getText().toString() : "";
            String clean = ReaderProfileLogic.normalizeName(raw);
            if (clean.isEmpty()) {
                Toast.makeText(ctx, "Ketik nama atau pilih tombol nama cepat di atas", Toast.LENGTH_SHORT).show();
                return;
            }
            ReaderProfileLogic.Profile created = prefs.addProfile(clean);
            if (created == null) {
                Toast.makeText(ctx, "Nama \"" + clean + "\" sudah dipakai atau batas 5 tercapai",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            dlg.dismiss();
            if (onCreated != null) onCreated.onPicked(created);
        });
        card.addView(btnSave);

        backdrop.addView(card);
        dlg.setContentView(backdrop);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        dlg.show();
        if (firstChip != null) firstChip.post(firstChip::requestFocus);
    }

    /** Formats a compact summary of saved readers for MainActivity's TERAKHIR BACA subtitle. */
    public static String formatMainSummary(Activity ctx, Prefs prefs) {
        List<ReaderProfileLogic.Profile> saved = ReaderProfileLogic.savedProfiles(prefs.getProfiles());
        if (saved.isEmpty()) {
            return "Bapak & Ibu · Pilih pembaca atau mulai Al-Fatihah";
        }
        if (saved.size() == 1) {
            ReaderProfileLogic.Profile only = saved.get(0);
            QuranRepo.SurahMeta sm = QuranRepo.getSurah(ctx, only.surah);
            int juz = QuranRepo.getJuzFor(ctx, only.surah, only.ayah);
            return only.name + ": QS. " + sm.number + " · " + sm.latin + " · Ayat " + only.ayah + " (Juz " + juz + ")";
        }
        StringBuilder sb = new StringBuilder();
        int shown = Math.min(2, saved.size());
        for (int i = 0; i < shown; i++) {
            ReaderProfileLogic.Profile pr = saved.get(i);
            QuranRepo.SurahMeta sm = QuranRepo.getSurah(ctx, pr.surah);
            if (i > 0) sb.append("  ·  ");
            sb.append(pr.name).append(": ").append(sm.latin).append(" ").append(pr.ayah);
        }
        if (saved.size() > 2) {
            sb.append("  ·  +").append(saved.size() - 2).append(" lainnya");
        }
        return sb.toString();
    }
}
