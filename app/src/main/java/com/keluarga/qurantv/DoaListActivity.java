package com.keluarga.qurantv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Screens 10 & 11: Daftar Doa & Wirid + Pencarian Instan (Ketik & Suara Mic Remote).
 * 100% offline database (321 prayers), Indonesian spelling-tolerant search, favorites,
 * and spacious 2-column TV cards using ThemePalette (Dark Zamrud / Light Kertas Mushaf).
 */
public final class DoaListActivity extends Activity {
    private static final int REQ_VOICE_SEARCH = 401;

    private Prefs prefs;
    private boolean builtDarkMode;
    private String selectedCategory = DoaSearchLogic.CAT_ALL;
    private String currentQuery = "";

    private EditText searchBox;
    private TextView btnClear;
    private TextView tvFavBadge;
    private TextView tvFooterCount;
    private LinearLayout categoryRow;
    private LinearLayout quickSearchRow;
    private RecyclerView recycler;
    private DoaGridAdapter adapter;

    private List<DoaSearchLogic.DoaItem> allItems = new ArrayList<>();
    private List<DoaSearchLogic.DoaItem> displayedItems = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemePalette.initFonts(this);
        prefs = new Prefs(this);
        allItems = DoaRepo.getAll(this);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (builtDarkMode != prefs.isDarkMode()) {
            buildUi();
        } else {
            refreshCategoryChips();
            refreshList();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VOICE_SEARCH && resultCode == RESULT_OK && data != null) {
            ArrayList<String> matches = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (matches != null && !matches.isEmpty()) {
                String cleaned = DoaSearchLogic.cleanVoiceQuery(matches.get(0));
                if (searchBox != null) {
                    searchBox.setText(cleaned);
                    searchBox.setSelection(cleaned.length());
                }
                currentQuery = cleaned;
                refreshList();
                Toast.makeText(this, "Mencari: \"" + cleaned + "\"", Toast.LENGTH_SHORT).show();
                if (recycler != null && !displayedItems.isEmpty()) {
                    recycler.post(() -> {
                        View first = recycler.getChildAt(0);
                        if (first != null) first.requestFocus();
                    });
                }
            }
        }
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

        TextView btnBack = makePill(p, "← Kembali", false, false);
        btnBack.setOnClickListener(v -> finish());
        top.addView(btnBack);

        TextView icon = new TextView(this);
        icon.setText("دعاء");
        icon.setTextColor(p.accent);
        icon.setTypeface(ThemePalette.arefBold(this));
        icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(ThemePalette.box(p.emeraldDeep, p.borderAccent, ThemePalette.dp(this, 1), ThemePalette.dp(this, 8)));
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(ThemePalette.dp(this, 34), ThemePalette.dp(this, 32));
        icLp.leftMargin = ThemePalette.dp(this, 12);
        icon.setLayoutParams(icLp);
        top.addView(icon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.leftMargin = ThemePalette.dp(this, 10);
        titleCol.setLayoutParams(tcLp);

        TextView title = new TextView(this);
        title.setText("Doa & Wirid");
        title.setTextColor(p.title);
        title.setTypeface(ThemePalette.interSemi(this));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        titleCol.addView(title);

        TextView sub = new TextView(this);
        sub.setText(allItems.size() + " Bacaan Lengkap · 100% Offline · LPMQ Isep Misbah");
        sub.setTextColor(p.muted);
        sub.setTypeface(ThemePalette.inter(this));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        titleCol.addView(sub);
        top.addView(titleCol);

        tvFavBadge = makePill(p, "★ Favorit", false, true);
        tvFavBadge.setOnClickListener(v -> {
            selectedCategory = DoaSearchLogic.CAT_FAVORITES;
            if (searchBox != null) searchBox.setText("");
            currentQuery = "";
            refreshCategoryChips();
            refreshList();
        });
        top.addView(tvFavBadge);
        root.addView(top);

        // === SEARCH + VOICE BAR ===
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 42));
        srLp.bottomMargin = ThemePalette.dp(this, 10);
        searchRow.setLayoutParams(srLp);

        searchBox = new EditText(this);
        searchBox.setHint("Ketik nama doa: \"Tahajjud\", \"Dhuha\", \"Istikharah\", \"Hajat\", \"Tahlil\"...");
        searchBox.setText(currentQuery);
        searchBox.setHintTextColor(p.muted);
        searchBox.setTextColor(p.title);
        searchBox.setTypeface(ThemePalette.inter(this));
        searchBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        searchBox.setSingleLine(true);
        searchBox.setBackground(ThemePalette.focusableCard(this, p.surface, p.border, p.surfaceFocus, p.accent, 10));
        searchBox.setPadding(ThemePalette.dp(this, 16), ThemePalette.dp(this, 8),
                ThemePalette.dp(this, 16), ThemePalette.dp(this, 8));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, ThemePalette.dp(this, 42), 1f);
        searchBox.setLayoutParams(sbLp);
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                currentQuery = s.toString();
                refreshList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        searchRow.addView(searchBox);

        btnClear = makePill(p, "✕ Hapus", false, false);
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ThemePalette.dp(this, 40));
        clLp.leftMargin = ThemePalette.dp(this, 8);
        btnClear.setLayoutParams(clLp);
        btnClear.setVisibility(currentQuery.trim().isEmpty() ? View.GONE : View.VISIBLE);
        btnClear.setOnClickListener(v -> {
            searchBox.setText("");
            currentQuery = "";
            refreshList();
        });
        searchRow.addView(btnClear);

        TextView btnVoice = new TextView(this);
        btnVoice.setText("🎙  Cari Suara (Mic)");
        btnVoice.setTextColor(p.accent);
        btnVoice.setTypeface(ThemePalette.interSemi(this));
        btnVoice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btnVoice.setGravity(Gravity.CENTER);
        btnVoice.setFocusable(true);
        btnVoice.setFocusableInTouchMode(true);
        btnVoice.setClickable(true);
        btnVoice.setPadding(ThemePalette.dp(this, 18), ThemePalette.dp(this, 8),
                ThemePalette.dp(this, 18), ThemePalette.dp(this, 8));
        btnVoice.setBackground(ThemePalette.focusableCard(
                this, p.emeraldDeep, p.borderAccent, p.accent, p.accent, 10));
        btnVoice.setOnFocusChangeListener((v, hasFocus) ->
                btnVoice.setTextColor(hasFocus ? p.accentTextOn : p.accent));
        LinearLayout.LayoutParams vbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ThemePalette.dp(this, 42));
        vbLp.leftMargin = ThemePalette.dp(this, 10);
        btnVoice.setLayoutParams(vbLp);
        btnVoice.setOnClickListener(v -> launchVoiceSearch());
        searchRow.addView(btnVoice);
        root.addView(searchRow);

        // === CATEGORY CHIPS ROW ===
        HorizontalScrollView catScroll = new HorizontalScrollView(this);
        catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        csLp.bottomMargin = ThemePalette.dp(this, 8);
        catScroll.setLayoutParams(csLp);

        categoryRow = new LinearLayout(this);
        categoryRow.setOrientation(LinearLayout.HORIZONTAL);
        catScroll.addView(categoryRow);
        root.addView(catScroll);

        // === POPULAR QUICK-SEARCH CHIPS (1-click without typing!) ===
        HorizontalScrollView quickScroll = new HorizontalScrollView(this);
        quickScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams qsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qsLp.bottomMargin = ThemePalette.dp(this, 10);
        quickScroll.setLayoutParams(qsLp);

        quickSearchRow = new LinearLayout(this);
        quickSearchRow.setOrientation(LinearLayout.HORIZONTAL);
        quickSearchRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView qLbl = new TextView(this);
        qLbl.setText("Populer:");
        qLbl.setTextColor(p.gold);
        qLbl.setTypeface(ThemePalette.interSemi(this));
        qLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        quickSearchRow.addView(qLbl);

        String[] popular = {"Tahajjud", "Dhuha", "Istikharah", "Hajat", "Qunut", "Wirid", "Tahlil", "Orang Tua", "Sakit", "Rezeki"};
        for (String kw : popular) {
            TextView chip = makeSmallChip(p, kw);
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qlp.leftMargin = ThemePalette.dp(this, 6);
            chip.setLayoutParams(qlp);
            chip.setOnClickListener(v -> {
                searchBox.setText(kw);
                searchBox.setSelection(kw.length());
                currentQuery = kw;
                refreshList();
                if (recycler != null && !displayedItems.isEmpty()) {
                    recycler.post(() -> {
                        View first = recycler.getChildAt(0);
                        if (first != null) first.requestFocus();
                    });
                }
            });
            quickSearchRow.addView(chip);
        }
        quickScroll.addView(quickSearchRow);
        root.addView(quickScroll);

        // === 2-COLUMN DOA GRID ===
        recycler = new RecyclerView(this);
        recycler.setLayoutManager(new GridLayoutManager(this, 2));
        recycler.setHasFixedSize(false);
        recycler.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        adapter = new DoaGridAdapter(p);
        recycler.setAdapter(adapter);
        root.addView(recycler);

        // === FOOTER HINTS ===
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 22));
        fLp.topMargin = ThemePalette.dp(this, 8);
        footer.setLayoutParams(fLp);

        TextView hintL = new TextView(this);
        hintL.setText("▲ ▼ ◀ ▶  Pilih Doa     ·     OK  Baca     ·     Cari Suara di Atas     ·     Kembali");
        hintL.setTextColor(p.muted);
        hintL.setTypeface(ThemePalette.inter(this));
        hintL.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        hintL.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        footer.addView(hintL);

        tvFooterCount = new TextView(this);
        tvFooterCount.setTextColor(p.accent);
        tvFooterCount.setTypeface(ThemePalette.inter(this));
        tvFooterCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        footer.addView(tvFooterCount);
        root.addView(footer);

        setContentView(root);
        refreshCategoryChips();
        refreshList();

        recycler.post(() -> {
            View first = recycler.getChildAt(0);
            if (first != null) {
                first.requestFocus();
            } else {
                btnVoice.requestFocus();
            }
        });
    }

    private void launchVoiceSearch() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID");
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "id-ID");
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Ucapkan nama doa (misal: Doa Tahajjud, Dhuha, Istikharah)");
        try {
            startActivityForResult(intent, REQ_VOICE_SEARCH);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Pencarian suara tidak tersedia di TV ini. Gunakan kolom ketik atau chip populer.", Toast.LENGTH_LONG).show();
            if (searchBox != null) searchBox.requestFocus();
        }
    }

    private void refreshCategoryChips() {
        if (categoryRow == null) return;
        ThemePalette p = ThemePalette.of(builtDarkMode);
        Set<String> favs = prefs.getDoaFavorites();
        if (tvFavBadge != null) {
            tvFavBadge.setText("★  " + favs.size() + " Favorit");
        }

        categoryRow.removeAllViews();
        List<String> tabs = new ArrayList<>();
        tabs.add(DoaSearchLogic.CAT_ALL);
        tabs.add(DoaSearchLogic.CAT_FAVORITES);
        tabs.addAll(DoaRepo.getCategories(this));

        for (int i = 0; i < tabs.size(); i++) {
            final String cat = tabs.get(i);
            boolean active = currentQuery.trim().isEmpty() && cat.equals(selectedCategory);
            boolean isFavTab = DoaSearchLogic.CAT_FAVORITES.equals(cat);

            int cnt = countInCategory(cat, favs);
            String label = isFavTab
                    ? ("★ Favorit (" + cnt + ")")
                    : (cat + " (" + cnt + ")");

            TextView chip = makePill(p, label, active, isFavTab);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = ThemePalette.dp(this, 8);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                selectedCategory = cat;
                if (!currentQuery.trim().isEmpty()) {
                    currentQuery = "";
                    searchBox.setText("");
                }
                refreshCategoryChips();
                refreshList();
            });
            categoryRow.addView(chip);
        }
    }

    private int countInCategory(String cat, Set<String> favs) {
        if (DoaSearchLogic.CAT_ALL.equals(cat)) return allItems.size();
        if (DoaSearchLogic.CAT_FAVORITES.equals(cat)) return favs.size();
        int c = 0;
        for (DoaSearchLogic.DoaItem it : allItems) {
            if (cat.equalsIgnoreCase(it.category)) c++;
        }
        return c;
    }

    private void refreshList() {
        Set<String> favs = prefs.getDoaFavorites();
        boolean hasQ = !currentQuery.trim().isEmpty();
        if (btnClear != null) {
            btnClear.setVisibility(hasQ ? View.VISIBLE : View.GONE);
        }

        displayedItems = DoaSearchLogic.search(allItems, selectedCategory, favs, currentQuery);
        if (adapter != null) {
            adapter.submit(displayedItems, favs);
        }
        if (tvFooterCount != null) {
            if (hasQ) {
                tvFooterCount.setText(displayedItems.size() + " hasil cocok untuk \"" + currentQuery.trim() + "\"");
            } else if (DoaSearchLogic.CAT_FAVORITES.equals(selectedCategory)) {
                tvFooterCount.setText(displayedItems.size() + " doa favorit tersimpan");
            } else {
                tvFooterCount.setText("Menampilkan " + displayedItems.size() + " bacaan di " + selectedCategory);
            }
        }
    }

    private void openDoa(DoaSearchLogic.DoaItem item) {
        ArrayList<String> contextIds = new ArrayList<>(displayedItems.size());
        for (DoaSearchLogic.DoaItem d : displayedItems) {
            contextIds.add(d.id);
        }
        Intent i = new Intent(this, DoaReaderActivity.class);
        i.putExtra(DoaReaderActivity.EXTRA_DOA_ID, item.id);
        i.putStringArrayListExtra(DoaReaderActivity.EXTRA_ID_LIST, contextIds);
        startActivity(i);
    }

    private TextView makePill(ThemePalette p, String label, boolean active, boolean goldTint) {
        TextView tv = new TextView(this);
        tv.setText(label);
        int normalColor = active ? p.title : (goldTint ? p.gold : p.body);
        tv.setTextColor(normalColor);
        tv.setTypeface(active ? ThemePalette.interSemi(this) : ThemePalette.inter(this));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setPadding(ThemePalette.dp(this, 13), ThemePalette.dp(this, 7),
                ThemePalette.dp(this, 13), ThemePalette.dp(this, 7));
        tv.setBackground(ThemePalette.focusablePill(
                this,
                active ? p.primary : p.surface,
                active ? p.accent : p.border,
                p.accent,
                p.accent));
        tv.setOnFocusChangeListener((v, hasFocus) ->
                tv.setTextColor(hasFocus ? p.accentTextOn : normalColor));
        return tv;
    }

    private TextView makeSmallChip(ThemePalette p, String label) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(p.body);
        tv.setTypeface(ThemePalette.inter(this));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        tv.setGravity(Gravity.CENTER);
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setPadding(ThemePalette.dp(this, 11), ThemePalette.dp(this, 5),
                ThemePalette.dp(this, 11), ThemePalette.dp(this, 5));
        tv.setBackground(ThemePalette.focusablePill(this, p.surface, p.border, p.accent, p.accent));
        tv.setOnFocusChangeListener((v, hasFocus) ->
                tv.setTextColor(hasFocus ? p.accentTextOn : p.body));
        return tv;
    }

    private final class DoaGridAdapter extends RecyclerView.Adapter<DoaGridAdapter.VH> {
        private final ThemePalette p;
        private List<DoaSearchLogic.DoaItem> list = new ArrayList<>();
        private Set<String> favs = java.util.Collections.emptySet();

        DoaGridAdapter(ThemePalette p) {
            this.p = p;
        }

        void submit(List<DoaSearchLogic.DoaItem> items, Set<String> favIds) {
            this.list = items;
            this.favs = favIds;
            notifyDataSetChanged();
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
            card.setBackground(ThemePalette.focusableCard(
                    DoaListActivity.this, p.surface, p.border, p.surfaceFocus, p.accent, 11));
            card.setPadding(ThemePalette.dp(DoaListActivity.this, 8), ThemePalette.dp(DoaListActivity.this, 10),
                    ThemePalette.dp(DoaListActivity.this, 14), ThemePalette.dp(DoaListActivity.this, 10));

            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(DoaListActivity.this, 96));
            int m = ThemePalette.dp(DoaListActivity.this, 6);
            lp.setMargins(m, m, m, m);
            card.setLayoutParams(lp);

            View focusBar = new View(parent.getContext());
            focusBar.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(DoaListActivity.this, 2)));
            LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                    ThemePalette.dp(DoaListActivity.this, 4), ThemePalette.dp(DoaListActivity.this, 68));
            fbLp.rightMargin = ThemePalette.dp(DoaListActivity.this, 10);
            focusBar.setLayoutParams(fbLp);
            focusBar.setVisibility(View.INVISIBLE);
            card.addView(focusBar);

            LinearLayout content = new LinearLayout(parent.getContext());
            content.setOrientation(LinearLayout.VERTICAL);
            content.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

            LinearLayout headerRow = new LinearLayout(parent.getContext());
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvTitle = new TextView(parent.getContext());
            tvTitle.setTextColor(p.title);
            tvTitle.setTypeface(ThemePalette.interSemi(DoaListActivity.this));
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            tvTitle.setSingleLine(true);
            tvTitle.setEllipsize(TextUtils.TruncateAt.END);
            tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            headerRow.addView(tvTitle);

            TextView tvFav = new TextView(parent.getContext());
            tvFav.setText("★ Favorit");
            tvFav.setTextColor(p.gold);
            tvFav.setTypeface(ThemePalette.interSemi(DoaListActivity.this));
            tvFav.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
            tvFav.setPadding(ThemePalette.dp(DoaListActivity.this, 8), ThemePalette.dp(DoaListActivity.this, 3),
                    ThemePalette.dp(DoaListActivity.this, 8), ThemePalette.dp(DoaListActivity.this, 3));
            tvFav.setBackground(ThemePalette.box(p.badgeBg, p.borderAccent, ThemePalette.dp(DoaListActivity.this, 1), ThemePalette.dp(DoaListActivity.this, 10)));
            LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fLp.leftMargin = ThemePalette.dp(DoaListActivity.this, 8);
            tvFav.setLayoutParams(fLp);
            headerRow.addView(tvFav);
            content.addView(headerRow);

            TextView tvMeta = new TextView(parent.getContext());
            tvMeta.setTextColor(p.muted);
            tvMeta.setTypeface(ThemePalette.inter(DoaListActivity.this));
            tvMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            tvMeta.setSingleLine(true);
            tvMeta.setEllipsize(TextUtils.TruncateAt.END);
            tvMeta.setPadding(0, ThemePalette.dp(DoaListActivity.this, 2), 0, ThemePalette.dp(DoaListActivity.this, 4));
            content.addView(tvMeta);

            TextView tvArabic = new TextView(parent.getContext());
            tvArabic.setTextColor(p.arabic);
            tvArabic.setTypeface(ThemePalette.lpmq(DoaListActivity.this));
            tvArabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
            tvArabic.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            tvArabic.setSingleLine(true);
            tvArabic.setEllipsize(TextUtils.TruncateAt.END);
            tvArabic.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            content.addView(tvArabic);

            card.addView(content);
            return new VH(card, focusBar, tvTitle, tvFav, tvMeta, tvArabic);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            final DoaSearchLogic.DoaItem item = list.get(position);
            h.tvTitle.setText(item.title);
            boolean isFav = favs.contains(item.id);
            h.tvFav.setVisibility(isFav ? View.VISIBLE : View.GONE);

            String meta = item.category;
            if (!item.source.isEmpty()) {
                meta = meta + "  ·  " + item.source;
            }
            h.tvMeta.setText(meta);
            String firstLineAr = item.arabic.replace('\n', ' ').trim();
            h.tvArabic.setText(firstLineAr);

            h.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                h.focusBar.setVisibility(hasFocus ? View.VISIBLE : View.INVISIBLE);
                h.tvMeta.setTextColor(hasFocus ? p.accent : p.muted);
                h.tvArabic.setTextColor(hasFocus ? p.arabicActive : p.arabic);
            });
            h.itemView.setOnClickListener(v -> openDoa(item));
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final View focusBar;
            final TextView tvTitle;
            final TextView tvFav;
            final TextView tvMeta;
            final TextView tvArabic;

            VH(View itemView, View focusBar, TextView tvTitle, TextView tvFav, TextView tvMeta, TextView tvArabic) {
                super(itemView);
                this.focusBar = focusBar;
                this.tvTitle = tvTitle;
                this.tvFav = tvFav;
                this.tvMeta = tvMeta;
                this.tvArabic = tvArabic;
            }
        }
    }
}
