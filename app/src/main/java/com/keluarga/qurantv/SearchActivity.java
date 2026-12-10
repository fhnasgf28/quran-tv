package com.keluarga.qurantv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

/**
 * Pencarian Surah ramah TV: input pencarian cepat + pintasan surah pilihan orang tua (Yasin, Al-Kahf, dll.).
 */
public final class SearchActivity extends Activity {
    private Prefs prefs;
    private RecyclerView recycler;
    private TextView countLabel;
    private EditText searchBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemePalette.initFonts(this);
        prefs = new Prefs(this);
        buildUi();
    }

    private void buildUi() {
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.canvas);
        int hPad = ThemePalette.dp(this, 36);
        root.setPadding(hPad, ThemePalette.dp(this, 20), hPad, ThemePalette.dp(this, 14));

        // Top bar
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 42));
        topLp.bottomMargin = ThemePalette.dp(this, 12);
        top.setLayoutParams(topLp);

        TextView btnBack = makePill(p, "← Menu Utama");
        btnBack.setOnClickListener(v -> finish());
        top.addView(btnBack);

        searchBox = new EditText(this);
        searchBox.setHint("Ketik nama surah atau nomor (misal: Yasin, Kahf, 36)...");
        searchBox.setHintTextColor(p.muted);
        searchBox.setTextColor(p.title);
        searchBox.setTypeface(ThemePalette.inter(this));
        searchBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        searchBox.setSingleLine(true);
        searchBox.setBackground(ThemePalette.focusableCard(this, p.surface, p.border, p.surfaceFocus, p.accent, 10));
        searchBox.setPadding(ThemePalette.dp(this, 16), ThemePalette.dp(this, 8),
                ThemePalette.dp(this, 16), ThemePalette.dp(this, 8));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, ThemePalette.dp(this, 40), 1f);
        sbLp.leftMargin = ThemePalette.dp(this, 12);
        sbLp.rightMargin = ThemePalette.dp(this, 10);
        searchBox.setLayoutParams(sbLp);
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateResults(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        top.addView(searchBox);

        TextView btnClear = makePill(p, "Reset");
        btnClear.setOnClickListener(v -> {
            searchBox.setText("");
            updateResults("");
        });
        top.addView(btnClear);
        root.addView(top);

        // Quick popular surah chips for parents (1-click without typing!)
        LinearLayout quickRow = new LinearLayout(this);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qLp.bottomMargin = ThemePalette.dp(this, 12);
        quickRow.setLayoutParams(qLp);

        TextView qTitle = new TextView(this);
        qTitle.setText("Surah Sering Dibaca:");
        qTitle.setTextColor(p.gold);
        qTitle.setTypeface(ThemePalette.interSemi(this));
        qTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        quickRow.addView(qTitle);

        int[] quickNums = {1, 18, 36, 55, 56, 67, 78};
        String[] quickLabels = {"Al-Fatihah", "Al-Kahf", "Yasin", "Ar-Rahman", "Al-Waqi'ah", "Al-Mulk", "Juz 30 (An-Naba')"};
        View firstQuick = null;
        for (int i = 0; i < quickNums.length; i++) {
            final int sn = quickNums[i];
            TextView chip = makePill(p, quickLabels[i]);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.leftMargin = ThemePalette.dp(this, 8);
            chip.setLayoutParams(clp);
            chip.setOnClickListener(v -> openSurah(sn));
            quickRow.addView(chip);
            if (i == 0) firstQuick = chip;
        }
        root.addView(quickRow);

        countLabel = new TextView(this);
        countLabel.setTextColor(p.muted);
        countLabel.setTypeface(ThemePalette.inter(this));
        countLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        countLabel.setPadding(0, 0, 0, ThemePalette.dp(this, 6));
        root.addView(countLabel);

        recycler = new RecyclerView(this);
        recycler.setLayoutManager(new GridLayoutManager(this, 3));
        recycler.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(recycler);

        setContentView(root);
        updateResults("");
        if (firstQuick != null) firstQuick.post(firstQuick::requestFocus);
    }

    private void updateResults(String query) {
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());
        List<QuranRepo.SurahMeta> matches = QuranRepo.searchSurahs(this, query);
        countLabel.setText(query.trim().isEmpty()
                ? "Menampilkan semua 114 surah — pilih pintasan di atas atau ketik nama surah"
                : "Ditemukan " + matches.size() + " surah untuk \"" + query.trim() + "\"");
        recycler.setAdapter(new ResultAdapter(matches, p));
    }

    private void openSurah(int surahNum) {
        Intent i = new Intent(this, ReaderActivity.class);
        i.putExtra(ReaderActivity.EXTRA_SURAH, surahNum);
        i.putExtra(ReaderActivity.EXTRA_AYAH, 1);
        startActivity(i);
    }

    private TextView makePill(ThemePalette p, String label) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(p.title);
        tv.setTypeface(ThemePalette.interSemi(this));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setBackground(ThemePalette.focusablePill(this, p.surface, p.border, p.surfaceFocus, p.accent));
        tv.setPadding(ThemePalette.dp(this, 12), ThemePalette.dp(this, 6),
                ThemePalette.dp(this, 12), ThemePalette.dp(this, 6));
        return tv;
    }

    private final class ResultAdapter extends RecyclerView.Adapter<ResultAdapter.VH> {
        private final List<QuranRepo.SurahMeta> items;
        private final ThemePalette p;

        ResultAdapter(List<QuranRepo.SurahMeta> items, ThemePalette p) {
            this.items = items;
            this.p = p;
        }

        final class VH extends RecyclerView.ViewHolder {
            final LinearLayout card;
            final TextView num, name, sub, ar;

            VH(LinearLayout card, TextView num, TextView name, TextView sub, TextView ar) {
                super(card);
                this.card = card;
                this.num = num;
                this.name = name;
                this.sub = sub;
                this.ar = ar;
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
            card.setPadding(ThemePalette.dp(parent.getContext(), 12), ThemePalette.dp(parent.getContext(), 10),
                    ThemePalette.dp(parent.getContext(), 14), ThemePalette.dp(parent.getContext(), 10));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(parent.getContext(), 68));
            int m = ThemePalette.dp(parent.getContext(), 5);
            lp.setMargins(m, m, m, m);
            card.setLayoutParams(lp);

            TextView num = new TextView(parent.getContext());
            num.setTextColor(p.gold);
            num.setTypeface(ThemePalette.interSemi(parent.getContext()));
            num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            num.setGravity(Gravity.CENTER);
            num.setBackground(ThemePalette.box(p.badgeBg, p.badgeBorder, ThemePalette.dp(parent.getContext(), 1), ThemePalette.dp(parent.getContext(), 8)));
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                    ThemePalette.dp(parent.getContext(), 32), ThemePalette.dp(parent.getContext(), 32));
            nLp.rightMargin = ThemePalette.dp(parent.getContext(), 10);
            num.setLayoutParams(nLp);
            card.addView(num);

            LinearLayout col = new LinearLayout(parent.getContext());
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView name = new TextView(parent.getContext());
            name.setTextColor(p.title);
            name.setTypeface(ThemePalette.interSemi(parent.getContext()));
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            name.setSingleLine(true);
            col.addView(name);

            TextView sub = new TextView(parent.getContext());
            sub.setTextColor(p.muted);
            sub.setTypeface(ThemePalette.inter(parent.getContext()));
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            sub.setSingleLine(true);
            col.addView(sub);
            card.addView(col);

            TextView ar = new TextView(parent.getContext());
            ar.setTextColor(p.arabic);
            ar.setTypeface(ThemePalette.aref(parent.getContext()));
            ar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            card.addView(ar);

            return new VH(card, num, name, sub, ar);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            QuranRepo.SurahMeta s = items.get(pos);
            h.num.setText(String.valueOf(s.number));
            h.name.setText(s.latin);
            h.sub.setText(s.meaning + " · " + s.ayahCount + " Ayat");
            h.ar.setText(s.arabic);
            h.card.setOnClickListener(v -> openSurah(s.number));
        }

        @Override
        public int getItemCount() { return items.size(); }
    }
}
