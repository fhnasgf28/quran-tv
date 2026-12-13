package com.keluarga.qurantv;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Screen 12: Halaman Baca Doa (Mode Gelap Zamrud / Mode Terang Kertas Mushaf).
 * Features large LPMQ Isep Misbah Arabic text, toggleable Latin transliteration,
 * Indonesian translation, reference strip, smooth scrolling for long prayers
 * (Tahajjud, Istikharah, Tahlil, Wirid), Favorites, and Prev/Next navigation.
 */
public final class DoaReaderActivity extends Activity {
    public static final String EXTRA_DOA_ID = "extra_doa_id";
    public static final String EXTRA_ID_LIST = "extra_id_list";

    private Prefs prefs;
    private List<DoaSearchLogic.DoaItem> playlist = new ArrayList<>();
    private int currentIndex = 0;

    private TextView tvTitle;
    private TextView tvMeta;
    private TextView btnFav;
    private TextView btnLatin;
    private TextView tvArabic;
    private TextView tvLatin;
    private TextView tvTranslation;
    private TextView tvSourceNote;
    private View noteBox;
    private ScrollView scrollView;
    private TextView tvNavStatus;
    private TextView btnPrev;
    private TextView btnNext;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ThemePalette.initFonts(this);
        prefs = new Prefs(this);

        loadPlaylist();
        buildUi();
        bindCurrentDoa();
    }

    private void loadPlaylist() {
        String targetId = getIntent().getStringExtra(EXTRA_DOA_ID);
        ArrayList<String> idList = getIntent().getStringArrayListExtra(EXTRA_ID_LIST);
        List<DoaSearchLogic.DoaItem> all = DoaRepo.getAll(this);

        playlist = new ArrayList<>();
        if (idList != null && !idList.isEmpty()) {
            for (String id : idList) {
                DoaSearchLogic.DoaItem found = DoaRepo.findById(this, id);
                if (found != null) playlist.add(found);
            }
        }
        if (playlist.isEmpty()) {
            playlist.addAll(all);
        }
        currentIndex = 0;
        if (targetId != null && !targetId.isEmpty()) {
            for (int i = 0; i < playlist.size(); i++) {
                if (targetId.equals(playlist.get(i).id)) {
                    currentIndex = i;
                    break;
                }
            }
        }
    }

    private void buildUi() {
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.canvas);
        int hPad = ThemePalette.dp(this, 36);
        root.setPadding(hPad, ThemePalette.dp(this, 18), hPad, ThemePalette.dp(this, 14));

        // === TOP BAR ===
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 40));
        topLp.bottomMargin = ThemePalette.dp(this, 12);
        top.setLayoutParams(topLp);

        TextView btnBack = makePill(p, "← Daftar Doa", p.title);
        btnBack.setOnClickListener(v -> finish());
        top.addView(btnBack);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.leftMargin = ThemePalette.dp(this, 12);
        tcLp.rightMargin = ThemePalette.dp(this, 12);
        titleCol.setLayoutParams(tcLp);

        tvTitle = new TextView(this);
        tvTitle.setTextColor(p.title);
        tvTitle.setTypeface(ThemePalette.interSemi(this));
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        tvTitle.setSingleLine(true);
        titleCol.addView(tvTitle);

        tvMeta = new TextView(this);
        tvMeta.setTextColor(p.gold);
        tvMeta.setTypeface(ThemePalette.interSemi(this));
        tvMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        tvMeta.setSingleLine(true);
        titleCol.addView(tvMeta);
        top.addView(titleCol);

        btnFav = makePill(p, "★ Favorit", p.gold);
        btnFav.setOnClickListener(v -> toggleFavorite());
        top.addView(btnFav);

        btnLatin = makePill(p, "Latin: Nyala", p.latin);
        LinearLayout.LayoutParams latLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        latLp.leftMargin = ThemePalette.dp(this, 8);
        btnLatin.setLayoutParams(latLp);
        btnLatin.setOnClickListener(v -> {
            prefs.setShowLatin(!prefs.isShowLatin());
            applyTextStyles();
        });
        top.addView(btnLatin);

        TextView btnSize = makePill(p, "A- / A+", p.title);
        LinearLayout.LayoutParams szLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        szLp.leftMargin = ThemePalette.dp(this, 8);
        btnSize.setLayoutParams(szLp);
        btnSize.setOnClickListener(v -> cycleArabicFontSize());
        top.addView(btnSize);
        root.addView(top);

        // === MAIN READING CARD (SMOOTH SCROLLABLE FOR LONG PRAYERS) ===
        LinearLayout cardShell = new LinearLayout(this);
        cardShell.setOrientation(LinearLayout.HORIZONTAL);
        cardShell.setBackground(ThemePalette.box(p.surface, p.border, ThemePalette.dp(this, 1), ThemePalette.dp(this, 12)));
        cardShell.setPadding(ThemePalette.dp(this, 10), ThemePalette.dp(this, 14),
                ThemePalette.dp(this, 18), ThemePalette.dp(this, 14));
        LinearLayout.LayoutParams shellLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        shellLp.bottomMargin = ThemePalette.dp(this, 12);
        cardShell.setLayoutParams(shellLp);

        View leftBar = new View(this);
        leftBar.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(this, 2)));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ThemePalette.dp(this, 4), ViewGroup.LayoutParams.MATCH_PARENT);
        barLp.rightMargin = ThemePalette.dp(this, 18);
        leftBar.setLayoutParams(barLp);
        cardShell.addView(leftBar);

        scrollView = new ScrollView(this);
        scrollView.setVerticalScrollBarEnabled(true);
        scrollView.setFocusable(true);
        scrollView.setFocusableInTouchMode(true);
        scrollView.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        LinearLayout contentCol = new LinearLayout(this);
        contentCol.setOrientation(LinearLayout.VERTICAL);
        contentCol.setPadding(0, ThemePalette.dp(this, 4), ThemePalette.dp(this, 10), ThemePalette.dp(this, 16));

        tvArabic = new TextView(this);
        tvArabic.setTextColor(p.arabicActive);
        tvArabic.setTypeface(ThemePalette.lpmq(this));
        tvArabic.setGravity(Gravity.END);
        tvArabic.setLineSpacing(ThemePalette.dp(this, 10), 1.35f);
        contentCol.addView(tvArabic);

        View div = new View(this);
        div.setBackgroundColor(p.border);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 1));
        divLp.topMargin = ThemePalette.dp(this, 16);
        divLp.bottomMargin = ThemePalette.dp(this, 14);
        div.setLayoutParams(divLp);
        contentCol.addView(div);

        tvLatin = new TextView(this);
        tvLatin.setTextColor(p.latin);
        tvLatin.setTypeface(ThemePalette.inter(this));
        tvLatin.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tvLatin.setLineSpacing(ThemePalette.dp(this, 4), 1.2f);
        tvLatin.setPadding(0, 0, 0, ThemePalette.dp(this, 12));
        contentCol.addView(tvLatin);

        tvTranslation = new TextView(this);
        tvTranslation.setTextColor(p.bodyActive);
        tvTranslation.setTypeface(ThemePalette.inter(this));
        tvTranslation.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tvTranslation.setLineSpacing(ThemePalette.dp(this, 5), 1.22f);
        contentCol.addView(tvTranslation);

        LinearLayout noteContainer = new LinearLayout(this);
        noteContainer.setOrientation(LinearLayout.HORIZONTAL);
        noteContainer.setBackground(ThemePalette.box(p.badgeBg, p.badgeBorder, ThemePalette.dp(this, 1), ThemePalette.dp(this, 8)));
        noteContainer.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 10),
                ThemePalette.dp(this, 14), ThemePalette.dp(this, 10));
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nLp.topMargin = ThemePalette.dp(this, 16);
        noteContainer.setLayoutParams(nLp);

        tvSourceNote = new TextView(this);
        tvSourceNote.setTextColor(p.muted);
        tvSourceNote.setTypeface(ThemePalette.inter(this));
        tvSourceNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvSourceNote.setLineSpacing(ThemePalette.dp(this, 3), 1.15f);
        noteContainer.addView(tvSourceNote);
        noteBox = noteContainer;
        contentCol.addView(noteContainer);

        scrollView.addView(contentCol);
        cardShell.addView(scrollView);
        root.addView(cardShell);

        // === BOTTOM NAVIGATION BAR ===
        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams navLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        navLp.bottomMargin = ThemePalette.dp(this, 8);
        navRow.setLayoutParams(navLp);

        btnPrev = makePill(p, "◀  Doa Sebelumnya", p.title);
        btnPrev.setOnClickListener(v -> stepDoa(-1));
        navRow.addView(btnPrev);

        tvNavStatus = new TextView(this);
        tvNavStatus.setTextColor(p.muted);
        tvNavStatus.setTypeface(ThemePalette.inter(this));
        tvNavStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvNavStatus.setGravity(Gravity.CENTER);
        tvNavStatus.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        navRow.addView(tvNavStatus);

        btnNext = makePill(p, "Doa Berikutnya  ▶", p.accent);
        btnNext.setOnClickListener(v -> stepDoa(1));
        navRow.addView(btnNext);
        root.addView(navRow);

        // === FOOTER ===
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        TextView hintL = new TextView(this);
        hintL.setText("▲ ▼  Gulir Halus     ·     ◀ ▶  Pindah Doa     ·     ★ Favorit di Atas     ·     Kembali");
        hintL.setTextColor(p.muted);
        hintL.setTypeface(ThemePalette.inter(this));
        hintL.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        hintL.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        footer.addView(hintL);

        TextView hintR = new TextView(this);
        hintR.setText("Layar Tetap Menyala  ·  Font LPMQ Kemenag");
        hintR.setTextColor(p.accent);
        hintR.setTypeface(ThemePalette.inter(this));
        hintR.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        footer.addView(hintR);
        root.addView(footer);

        setContentView(root);
        scrollView.post(scrollView::requestFocus);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && scrollView != null && scrollView.hasFocus()) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                int step = ThemePalette.dp(this, 90);
                if (scrollView.canScrollVertically(1)) {
                    scrollView.smoothScrollBy(0, step);
                    return true;
                }
            } else if (code == KeyEvent.KEYCODE_DPAD_UP) {
                int step = ThemePalette.dp(this, 90);
                if (scrollView.canScrollVertically(-1)) {
                    scrollView.smoothScrollBy(0, -step);
                    return true;
                }
            } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                stepDoa(1);
                return true;
            } else if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                stepDoa(-1);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void bindCurrentDoa() {
        if (playlist.isEmpty()) return;
        DoaSearchLogic.DoaItem item = playlist.get(currentIndex);
        tvTitle.setText(item.title);
        tvMeta.setText(item.category + (item.source.isEmpty() ? "" : "  ·  " + item.source));
        tvArabic.setText(item.arabic);

        if (item.latin.isEmpty()) {
            tvLatin.setVisibility(View.GONE);
        } else {
            tvLatin.setText(item.latin);
        }

        if (item.translation.isEmpty()) {
            tvTranslation.setVisibility(View.GONE);
        } else {
            tvTranslation.setVisibility(View.VISIBLE);
            tvTranslation.setText("\"" + item.translation + "\"");
        }

        if (item.source.isEmpty()) {
            noteBox.setVisibility(View.GONE);
        } else {
            noteBox.setVisibility(View.VISIBLE);
            tvSourceNote.setText("Keterangan / Rujukan: " + item.source);
        }

        tvNavStatus.setText("▲ ▼ Gulir Halus  ·  " + (currentIndex + 1) + " / " + playlist.size());
        btnPrev.setAlpha(currentIndex > 0 ? 1f : 0.45f);
        btnNext.setAlpha(currentIndex < playlist.size() - 1 ? 1f : 0.45f);

        applyTextStyles();
        updateFavButton();
        scrollView.post(() -> scrollView.scrollTo(0, 0));
    }

    private void applyTextStyles() {
        // Keep Doa Arabic readable and balanced (slightly gentler scale than 1-line ayah so long prayers breathe)
        float baseSp = Math.max(26f, prefs.getArabicSizeSp() - 6f);
        tvArabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseSp);
        boolean showLat = prefs.isShowLatin();
        btnLatin.setText(showLat ? "Latin: Nyala" : "Latin: Mati");
        if (!playlist.isEmpty() && !playlist.get(currentIndex).latin.isEmpty()) {
            tvLatin.setVisibility(showLat ? View.VISIBLE : View.GONE);
        }
    }

    private void updateFavButton() {
        if (playlist.isEmpty()) return;
        boolean fav = prefs.isDoaFavorite(playlist.get(currentIndex).id);
        btnFav.setText(fav ? "★ Tersimpan" : "☆ Simpan Favorit");
    }

    private void toggleFavorite() {
        if (playlist.isEmpty()) return;
        DoaSearchLogic.DoaItem item = playlist.get(currentIndex);
        boolean added = prefs.toggleDoaFavorite(item.id);
        updateFavButton();
        Toast.makeText(this,
                added ? "Ditambahkan ke Doa Favorit." : "Dihapus dari Doa Favorit.",
                Toast.LENGTH_SHORT).show();
    }

    private void cycleArabicFontSize() {
        int cur = prefs.getArabicSizePx();
        int next = cur == Prefs.SIZE_MEDIUM
                ? Prefs.SIZE_LARGE
                : (cur == Prefs.SIZE_LARGE ? Prefs.SIZE_XLARGE : Prefs.SIZE_MEDIUM);
        prefs.setArabicSizePx(next);
        applyTextStyles();
        Toast.makeText(this, "Ukuran huruf Arab: " + next + "px", Toast.LENGTH_SHORT).show();
    }

    private void stepDoa(int delta) {
        if (playlist.isEmpty()) return;
        int target = currentIndex + delta;
        if (target < 0 || target >= playlist.size()) {
            Toast.makeText(this, delta < 0 ? "Ini doa pertama di daftar." : "Ini doa terakhir di daftar.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        currentIndex = target;
        bindCurrentDoa();
    }

    private TextView makePill(ThemePalette p, String label, int normalColor) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(normalColor);
        tv.setTypeface(ThemePalette.interSemi(this));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setPadding(ThemePalette.dp(this, 13), ThemePalette.dp(this, 7),
                ThemePalette.dp(this, 13), ThemePalette.dp(this, 7));
        tv.setBackground(ThemePalette.focusablePill(this, p.surface, p.border, p.accent, p.accent));
        tv.setOnFocusChangeListener((v, hasFocus) ->
                tv.setTextColor(hasFocus ? p.accentTextOn : normalColor));
        return tv;
    }
}
