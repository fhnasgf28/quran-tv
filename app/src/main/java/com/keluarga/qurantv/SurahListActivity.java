package com.keluarga.qurantv;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.Locale;

/**
 * Screen 02: Daftar Surah (Menu Baca Qur'an) with Surah / Juz (1-30) / Penanda (Bookmarks) tabs.
 */
public final class SurahListActivity extends Activity {
    private static final int TAB_SURAH = 0;
    private static final int TAB_JUZ = 1;
    private static final int TAB_BOOKMARKS = 2;

    private Prefs prefs;
    private int currentTab = TAB_SURAH;
    private boolean builtDarkMode;
    private RecyclerView recycler;
    private TextView tabSurah, tabJuz, tabBookmark;
    private TextView heroTag, heroTitle, heroSub, heroCallig;
    private View heroCard;
    private TextView emptyView;
    private Dialog activeDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemePalette.initFonts(this);
        prefs = new Prefs(this);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (builtDarkMode != prefs.isDarkMode()) {
            buildUi();
        } else {
            refreshHeroAndList();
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

    private void buildUi() {
        builtDarkMode = prefs.isDarkMode();
        ThemePalette p = ThemePalette.of(builtDarkMode);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.canvas);
        int hPad = ThemePalette.dp(this, 36);
        root.setPadding(hPad, ThemePalette.dp(this, 20), hPad, ThemePalette.dp(this, 14));

        // === TOP BAR ===
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 38));
        topLp.bottomMargin = ThemePalette.dp(this, 12);
        top.setLayoutParams(topLp);

        TextView btnBack = makePill(p, "← Menu Utama", false);
        btnBack.setOnClickListener(v -> finish());
        top.addView(btnBack);

        TextView heading = new TextView(this);
        heading.setText("Baca Al-Qur'an");
        heading.setTextColor(p.title);
        heading.setTypeface(ThemePalette.interSemi(this));
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hLp.leftMargin = ThemePalette.dp(this, 14);
        heading.setLayoutParams(hLp);
        top.addView(heading);

        // Tabs
        tabSurah = makePill(p, "114 Surah", currentTab == TAB_SURAH);
        tabSurah.setOnClickListener(v -> switchTab(TAB_SURAH));
        top.addView(tabSurah);

        tabJuz = makePill(p, "30 Juz", currentTab == TAB_JUZ);
        addLeftMargin(tabJuz, 6);
        tabJuz.setOnClickListener(v -> switchTab(TAB_JUZ));
        top.addView(tabJuz);

        tabBookmark = makePill(p, "Penanda", currentTab == TAB_BOOKMARKS);
        addLeftMargin(tabBookmark, 6);
        tabBookmark.setOnClickListener(v -> switchTab(TAB_BOOKMARKS));
        top.addView(tabBookmark);

        TextView btnSearch = makePill(p, "Cari", false);
        addLeftMargin(btnSearch, 12);
        btnSearch.setOnClickListener(v -> startActivity(new Intent(this, SearchActivity.class)));
        top.addView(btnSearch);

        TextView btnTheme = makePill(p, prefs.isDarkMode() ? "Kertas Mushaf" : "Mode Gelap", false);
        addLeftMargin(btnTheme, 6);
        btnTheme.setOnClickListener(v -> {
            prefs.setDarkMode(!prefs.isDarkMode());
            buildUi();
        });
        top.addView(btnTheme);

        root.addView(top);

        // === HERO LAST READ BANNER ===
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setFocusable(true);
        hero.setFocusableInTouchMode(true);
        hero.setClickable(true);
        hero.setBackground(ThemePalette.focusableCard(this, p.emeraldDeep, p.borderAccent, p.surfaceFocus, p.accent, 12));
        hero.setPadding(ThemePalette.dp(this, 18), ThemePalette.dp(this, 12),
                ThemePalette.dp(this, 20), ThemePalette.dp(this, 12));
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 76));
        heroLp.bottomMargin = ThemePalette.dp(this, 12);
        hero.setLayoutParams(heroLp);

        LinearLayout heroLeft = new LinearLayout(this);
        heroLeft.setOrientation(LinearLayout.VERTICAL);
        heroLeft.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        heroTag = new TextView(this);
        heroTag.setText("TERAKHIR DIBACA  ·  TEKAN OK UNTUK LANJUT");
        heroTag.setTextColor(p.gold);
        heroTag.setTypeface(ThemePalette.interSemi(this));
        heroTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        heroLeft.addView(heroTag);

        heroTitle = new TextView(this);
        heroTitle.setTextColor(p.title);
        heroTitle.setTypeface(ThemePalette.interSemi(this));
        heroTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        heroLeft.addView(heroTitle);

        heroSub = new TextView(this);
        heroSub.setTextColor(p.body);
        heroSub.setTypeface(ThemePalette.inter(this));
        heroSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        heroLeft.addView(heroSub);
        hero.addView(heroLeft);

        heroCallig = new TextView(this);
        heroCallig.setTextColor(p.gold);
        heroCallig.setTypeface(ThemePalette.arefBold(this));
        heroCallig.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        heroCallig.setPadding(ThemePalette.dp(this, 12), 0, ThemePalette.dp(this, 12), 0);
        hero.addView(heroCallig);

        TextView heroCta = new TextView(this);
        heroCta.setText("Lanjut Baca →");
        heroCta.setTextColor(p.accentTextOn);
        heroCta.setTypeface(ThemePalette.interSemi(this));
        heroCta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        heroCta.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(this, 14)));
        heroCta.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 7),
                ThemePalette.dp(this, 14), ThemePalette.dp(this, 7));
        hero.addView(heroCta);

        hero.setOnClickListener(v -> {
            if (activeDialog != null && activeDialog.isShowing()) {
                activeDialog.dismiss();
            }
            activeDialog = ReaderProfileDialog.showOpenPicker(this, prefs,
                    profile -> openReader(profile.surah, profile.ayah, profile.id));
            activeDialog.setOnDismissListener(d -> refreshHeroAndList());
        });
        heroCard = hero;
        root.addView(hero);

        // === EMPTY VIEW (for Bookmarks tab when empty) ===
        emptyView = new TextView(this);
        emptyView.setText("Belum ada penanda tersimpan.\nSaat membaca ayat, tekan tombol OK lalu pilih \"Tambah ke Daftar Penanda\".");
        emptyView.setTextColor(p.muted);
        emptyView.setTypeface(ThemePalette.inter(this));
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setVisibility(View.GONE);
        emptyView.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(emptyView);

        // === GRID RECYCLERVIEW ===
        recycler = new RecyclerView(this);
        recycler.setLayoutManager(new GridLayoutManager(this, 3));
        recycler.setClipToPadding(false);
        recycler.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(recycler);

        // Footer hints
        TextView hint = new TextView(this);
        hint.setText("▲ ▼ ◀ ▶  Geser Pilihan     ·     OK  Buka Surah / Juz     ·     Kembali  Menu Utama");
        hint.setTextColor(p.muted);
        hint.setTypeface(ThemePalette.inter(this));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        hint.setPadding(0, ThemePalette.dp(this, 8), 0, 0);
        root.addView(hint);

        setContentView(root);
        refreshHeroAndList();
        heroCard.post(heroCard::requestFocus);
    }

    private void switchTab(int tab) {
        currentTab = tab;
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());
        stylePill(tabSurah, p, currentTab == TAB_SURAH);
        stylePill(tabJuz, p, currentTab == TAB_JUZ);
        stylePill(tabBookmark, p, currentTab == TAB_BOOKMARKS);
        refreshHeroAndList();
    }

    private void refreshHeroAndList() {
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());
        List<ReaderProfileLogic.Profile> profiles = prefs.getProfiles();
        ReaderProfileLogic.Profile recent = ReaderProfileLogic.mostRecentSaved(profiles);
        List<ReaderProfileLogic.Profile> saved = ReaderProfileLogic.savedProfiles(profiles);
        int ls = recent != null ? recent.surah : prefs.getLastSurah();
        int la = recent != null ? recent.ayah : prefs.getLastAyah();
        QuranRepo.SurahMeta sm = QuranRepo.getSurah(this, ls);
        int juz = QuranRepo.getJuzFor(this, ls, la);
        if (recent != null) {
            heroTag.setText("TERAKHIR DIBACA (" + recent.name.toUpperCase(Locale.ROOT)
                    + ")  ·  TEKAN OK UNTUK LANJUT / GANTI PEMBACA");
        } else {
            heroTag.setText("TERAKHIR DIBACA KELUARGA  ·  TEKAN OK UNTUK PILIH PEMBACA");
        }
        heroTitle.setText("QS. " + sm.number + " · " + sm.latin);
        String extraReaders = saved.size() > 1 ? ("  ·  +" + (saved.size() - 1) + " pembaca lain") : "";
        heroSub.setText("Ayat " + la + " dari " + sm.ayahCount + "  ·  Juz " + juz
                + "  ·  " + sm.revelation + extraReaders);
        heroCallig.setText(sm.arabic);
        heroCard.setVisibility(currentTab == TAB_SURAH ? View.VISIBLE : View.GONE);

        if (currentTab == TAB_SURAH) {
            emptyView.setVisibility(View.GONE);
            recycler.setVisibility(View.VISIBLE);
            recycler.setLayoutManager(new GridLayoutManager(this, 3));
            recycler.setAdapter(new SurahAdapter(QuranRepo.getSurahs(this), p, ls));
        } else if (currentTab == TAB_JUZ) {
            emptyView.setVisibility(View.GONE);
            recycler.setVisibility(View.VISIBLE);
            recycler.setLayoutManager(new GridLayoutManager(this, 3));
            recycler.setAdapter(new JuzAdapter(QuranRepo.getJuzList(this), p));
        } else {
            List<Prefs.Bookmark> bms = prefs.getBookmarks();
            if (bms.isEmpty()) {
                recycler.setVisibility(View.GONE);
                emptyView.setVisibility(View.VISIBLE);
            } else {
                emptyView.setVisibility(View.GONE);
                recycler.setVisibility(View.VISIBLE);
                recycler.setLayoutManager(new GridLayoutManager(this, 2));
                recycler.setAdapter(new BookmarkAdapter(bms, p));
            }
        }
    }

    private void openReader(int surah, int ayah) {
        openReader(surah, ayah, null);
    }

    private void openReader(int surah, int ayah, String profileId) {
        Intent i = new Intent(this, ReaderActivity.class);
        i.putExtra(ReaderActivity.EXTRA_SURAH, surah);
        i.putExtra(ReaderActivity.EXTRA_AYAH, ayah);
        if (profileId != null && !profileId.isEmpty()) {
            i.putExtra(ReaderActivity.EXTRA_PROFILE_ID, profileId);
        }
        startActivity(i);
    }

    private TextView makePill(ThemePalette p, String label, boolean active) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setTypeface(ThemePalette.interSemi(this));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 6),
                ThemePalette.dp(this, 14), ThemePalette.dp(this, 6));
        stylePill(tv, p, active);
        return tv;
    }

    private void stylePill(TextView tv, ThemePalette p, boolean active) {
        tv.setTextColor(active ? Color.parseColor("#F5F2EA") : p.body);
        tv.setBackground(ThemePalette.focusablePill(this,
                active ? p.primary : p.surface,
                active ? Color.TRANSPARENT : p.border,
                p.surfaceFocus, p.accent));
    }

    private void addLeftMargin(View v, int dpVal) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = ThemePalette.dp(this, dpVal);
        v.setLayoutParams(lp);
    }

    // === ADAPTERS ===
    private final class SurahAdapter extends RecyclerView.Adapter<SurahAdapter.VH> {
        private final List<QuranRepo.SurahMeta> items;
        private final ThemePalette p;
        private final int lastSurah;

        SurahAdapter(List<QuranRepo.SurahMeta> items, ThemePalette p, int lastSurah) {
            this.items = items;
            this.p = p;
            this.lastSurah = lastSurah;
        }

        final class VH extends RecyclerView.ViewHolder {
            final LinearLayout card;
            final TextView num, name, sub, arabic;

            VH(LinearLayout card, TextView num, TextView name, TextView sub, TextView arabic) {
                super(card);
                this.card = card;
                this.num = num;
                this.name = name;
                this.sub = sub;
                this.arabic = arabic;
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout card = new LinearLayout(parent.getContext());
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
            card.setClickable(true);
            card.setPadding(ThemePalette.dp(parent.getContext(), 12), ThemePalette.dp(parent.getContext(), 10),
                    ThemePalette.dp(parent.getContext(), 14), ThemePalette.dp(parent.getContext(), 10));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(parent.getContext(), 72));
            int m = ThemePalette.dp(parent.getContext(), 5);
            lp.setMargins(m, m, m, m);
            card.setLayoutParams(lp);

            TextView num = new TextView(parent.getContext());
            num.setTypeface(ThemePalette.interSemi(parent.getContext()));
            num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            num.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                    ThemePalette.dp(parent.getContext(), 32), ThemePalette.dp(parent.getContext(), 32));
            nLp.rightMargin = ThemePalette.dp(parent.getContext(), 10);
            num.setLayoutParams(nLp);
            card.addView(num);

            LinearLayout col = new LinearLayout(parent.getContext());
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView name = new TextView(parent.getContext());
            name.setTypeface(ThemePalette.interSemi(parent.getContext()));
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            name.setSingleLine(true);
            col.addView(name);

            TextView sub = new TextView(parent.getContext());
            sub.setTypeface(ThemePalette.inter(parent.getContext()));
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            sub.setSingleLine(true);
            col.addView(sub);
            card.addView(col);

            TextView arabic = new TextView(parent.getContext());
            arabic.setTypeface(ThemePalette.aref(parent.getContext()));
            arabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
            arabic.setGravity(Gravity.END);
            arabic.setPadding(ThemePalette.dp(parent.getContext(), 6), 0, 0, 0);
            card.addView(arabic);

            return new VH(card, num, name, sub, arabic);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            QuranRepo.SurahMeta s = items.get(pos);
            boolean isLast = (s.number == lastSurah && prefs.hasLastRead());
            h.card.setBackground(ThemePalette.focusableCard(SurahListActivity.this,
                    isLast ? p.emeraldDeep : p.surface,
                    isLast ? p.borderAccent : p.border,
                    p.surfaceFocus, p.accent, 10));
            h.num.setText(String.valueOf(s.number));
            h.num.setTextColor(isLast ? p.accentTextOn : p.gold);
            h.num.setBackground(ThemePalette.box(
                    isLast ? p.gold : p.badgeBg,
                    isLast ? Color.TRANSPARENT : p.badgeBorder,
                    isLast ? 0 : ThemePalette.dp(SurahListActivity.this, 1),
                    ThemePalette.dp(SurahListActivity.this, 8)));
            h.name.setText(s.latin);
            h.name.setTextColor(isLast ? p.accent : p.title);
            h.sub.setText(s.meaning + " · " + s.ayahCount + " Ayat");
            h.sub.setTextColor(p.muted);
            h.arabic.setText(s.arabic);
            h.arabic.setTextColor(isLast ? p.gold : p.arabic);
            h.card.setOnClickListener(v -> openReader(s.number, 1));
        }

        @Override
        public int getItemCount() { return items.size(); }
    }

    private final class JuzAdapter extends RecyclerView.Adapter<JuzAdapter.VH> {
        private final List<QuranRepo.JuzMeta> items;
        private final ThemePalette p;

        JuzAdapter(List<QuranRepo.JuzMeta> items, ThemePalette p) {
            this.items = items;
            this.p = p;
        }

        final class VH extends RecyclerView.ViewHolder {
            final LinearLayout card;
            final TextView badge, title, sub;

            VH(LinearLayout card, TextView badge, TextView title, TextView sub) {
                super(card);
                this.card = card;
                this.badge = badge;
                this.title = title;
                this.sub = sub;
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout card = new LinearLayout(parent.getContext());
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
            card.setClickable(true);
            card.setBackground(ThemePalette.focusableCard(parent.getContext(), p.surface, p.border, p.surfaceFocus, p.accent, 10));
            card.setPadding(ThemePalette.dp(parent.getContext(), 14), ThemePalette.dp(parent.getContext(), 10),
                    ThemePalette.dp(parent.getContext(), 14), ThemePalette.dp(parent.getContext(), 10));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(parent.getContext(), 68));
            int m = ThemePalette.dp(parent.getContext(), 5);
            lp.setMargins(m, m, m, m);
            card.setLayoutParams(lp);

            TextView badge = new TextView(parent.getContext());
            badge.setTextColor(p.gold);
            badge.setTypeface(ThemePalette.interSemi(parent.getContext()));
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(ThemePalette.box(p.badgeBg, p.badgeBorder, ThemePalette.dp(parent.getContext(), 1), ThemePalette.dp(parent.getContext(), 8)));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ThemePalette.dp(parent.getContext(), 34), ThemePalette.dp(parent.getContext(), 34));
            bLp.rightMargin = ThemePalette.dp(parent.getContext(), 12);
            badge.setLayoutParams(bLp);
            card.addView(badge);

            LinearLayout col = new LinearLayout(parent.getContext());
            col.setOrientation(LinearLayout.VERTICAL);
            TextView title = new TextView(parent.getContext());
            title.setTextColor(p.title);
            title.setTypeface(ThemePalette.interSemi(parent.getContext()));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            col.addView(title);

            TextView sub = new TextView(parent.getContext());
            sub.setTextColor(p.muted);
            sub.setTypeface(ThemePalette.inter(parent.getContext()));
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            col.addView(sub);
            card.addView(col);

            return new VH(card, badge, title, sub);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            QuranRepo.JuzMeta j = items.get(pos);
            h.badge.setText(String.valueOf(j.juz));
            h.title.setText("Juz " + j.juz);
            h.sub.setText("Mulai: " + j.label);
            h.card.setOnClickListener(v -> openReader(j.startSurah, j.startAyah));
        }

        @Override
        public int getItemCount() { return items.size(); }
    }

    private final class BookmarkAdapter extends RecyclerView.Adapter<BookmarkAdapter.VH> {
        private final List<Prefs.Bookmark> items;
        private final ThemePalette p;

        BookmarkAdapter(List<Prefs.Bookmark> items, ThemePalette p) {
            this.items = items;
            this.p = p;
        }

        final class VH extends RecyclerView.ViewHolder {
            final LinearLayout card;
            final TextView title, sub, arabic;

            VH(LinearLayout card, TextView title, TextView sub, TextView arabic) {
                super(card);
                this.card = card;
                this.title = title;
                this.sub = sub;
                this.arabic = arabic;
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout card = new LinearLayout(parent.getContext());
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
            card.setClickable(true);
            card.setBackground(ThemePalette.focusableCard(parent.getContext(), p.surface, p.border, p.surfaceFocus, p.accent, 10));
            card.setPadding(ThemePalette.dp(parent.getContext(), 16), ThemePalette.dp(parent.getContext(), 12),
                    ThemePalette.dp(parent.getContext(), 16), ThemePalette.dp(parent.getContext(), 12));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(parent.getContext(), 76));
            int m = ThemePalette.dp(parent.getContext(), 6);
            lp.setMargins(m, m, m, m);
            card.setLayoutParams(lp);

            LinearLayout col = new LinearLayout(parent.getContext());
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView title = new TextView(parent.getContext());
            title.setTextColor(p.title);
            title.setTypeface(ThemePalette.interSemi(parent.getContext()));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            col.addView(title);

            TextView sub = new TextView(parent.getContext());
            sub.setTextColor(p.muted);
            sub.setTypeface(ThemePalette.inter(parent.getContext()));
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            col.addView(sub);
            card.addView(col);

            TextView arabic = new TextView(parent.getContext());
            arabic.setTextColor(p.gold);
            arabic.setTypeface(ThemePalette.aref(parent.getContext()));
            arabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            card.addView(arabic);

            return new VH(card, title, sub, arabic);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            Prefs.Bookmark b = items.get(pos);
            QuranRepo.SurahMeta sm = QuranRepo.getSurah(SurahListActivity.this, b.surah);
            int juz = QuranRepo.getJuzFor(SurahListActivity.this, b.surah, b.ayah);
            h.title.setText("QS. " + sm.number + " · " + sm.latin + " · Ayat " + b.ayah);
            h.sub.setText("Juz " + juz + "  ·  Tekan OK untuk baca  ·  Tahan OK untuk hapus");
            h.arabic.setText(sm.arabic);
            h.card.setOnClickListener(v -> openReader(b.surah, b.ayah));
            h.card.setOnLongClickListener(v -> {
                prefs.removeBookmark(b.surah, b.ayah);
                Toast.makeText(SurahListActivity.this, "Penanda dihapus", Toast.LENGTH_SHORT).show();
                refreshHeroAndList();
                return true;
            });
        }

        @Override
        public int getItemCount() { return items.size(); }
    }
}
