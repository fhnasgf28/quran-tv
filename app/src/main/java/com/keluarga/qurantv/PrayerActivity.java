package com.keluarga.qurantv;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Calendar;
import java.util.Locale;

/**
 * Screen 06: Jadwal Sholat Hari Ini (100% Offline Standar Kemenag RI + Pemilih 59 Kota Indonesia).
 */
public final class PrayerActivity extends Activity {
    private Prefs prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemePalette.initFonts(this);
        prefs = new Prefs(this);
        buildUi();
    }

    private void buildUi() {
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());
        IndonesianCities.City city = IndonesianCities.ALL[prefs.getCityIndex()];
        Calendar now = Calendar.getInstance();
        PrayerTimes.DaySchedule sched = PrayerTimes.calculateToday(city);
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        PrayerTimes.NextPrayer np = PrayerTimes.getNextPrayer(sched, nowMin);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.canvas);
        int hPad = ThemePalette.dp(this, 36);
        root.setPadding(hPad, ThemePalette.dp(this, 22), hPad, ThemePalette.dp(this, 16));

        // === TOP BAR ===
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 40));
        topLp.bottomMargin = ThemePalette.dp(this, 14);
        top.setLayoutParams(topLp);

        TextView btnBack = makePill(p, "← Menu Utama", p.surface, p.title, p.border);
        btnBack.setOnClickListener(v -> finish());
        top.addView(btnBack);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.leftMargin = ThemePalette.dp(this, 14);
        titleCol.setLayoutParams(tcLp);

        TextView title = new TextView(this);
        title.setText("Jadwal Sholat Hari Ini");
        title.setTextColor(p.title);
        title.setTypeface(ThemePalette.interSemi(this));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        titleCol.addView(title);

        String hijri = PrayerTimes.formatHijriId(now);
        TextView date = new TextView(this);
        date.setText(PrayerTimes.formatGregorianId(now) + (hijri.isEmpty() ? "" : "  ·  " + hijri));
        date.setTextColor(p.muted);
        date.setTypeface(ThemePalette.inter(this));
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        titleCol.addView(date);
        top.addView(titleCol);

        TextView btnCity = makePill(p, "Ubah Kota: " + city.displayName(), p.emeraldDeep, p.accent, p.borderAccent);
        btnCity.setOnClickListener(v -> showCityPicker());
        top.addView(btnCity);
        root.addView(top);

        // === NEXT PRAYER HERO BANNER ===
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setBackground(ThemePalette.box(p.emeraldDeep, p.borderAccent, ThemePalette.dp(this, 1.5f), ThemePalette.dp(this, 12)));
        hero.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 16),
                ThemePalette.dp(this, 24), ThemePalette.dp(this, 16));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 108));
        hLp.bottomMargin = ThemePalette.dp(this, 16);
        hero.setLayoutParams(hLp);

        View bar = new View(this);
        bar.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(this, 2)));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ThemePalette.dp(this, 4), ViewGroup.LayoutParams.MATCH_PARENT);
        barLp.rightMargin = ThemePalette.dp(this, 16);
        bar.setLayoutParams(barLp);
        hero.addView(bar);

        LinearLayout hLeft = new LinearLayout(this);
        hLeft.setOrientation(LinearLayout.VERTICAL);
        hLeft.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView hTag = new TextView(this);
        hTag.setText("SHOLAT BERIKUTNYA · " + city.name.toUpperCase(Locale.ROOT) + " (" + city.tzLabel + ")");
        hTag.setTextColor(p.gold);
        hTag.setTypeface(ThemePalette.interSemi(this));
        hTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        hLeft.addView(hTag);

        TextView hName = new TextView(this);
        hName.setText("Menuju Waktu " + np.name);
        hName.setTextColor(p.title);
        hName.setTypeface(ThemePalette.interSemi(this));
        hName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        hLeft.addView(hName);

        TextView hSub = new TextView(this);
        hSub.setText(PrayerTimes.formatRemaining(np.minutesRemaining)
                + "  ·  Waktu Imsak: " + PrayerTimes.formatHm(sched.imsakMin) + " " + city.tzLabel);
        hSub.setTextColor(p.body);
        hSub.setTypeface(ThemePalette.inter(this));
        hSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hSub.setPadding(0, ThemePalette.dp(this, 4), 0, 0);
        hLeft.addView(hSub);
        hero.addView(hLeft);

        TextView hClock = new TextView(this);
        hClock.setText(PrayerTimes.formatHm(np.timeMinutes));
        hClock.setTextColor(p.accent);
        hClock.setTypeface(ThemePalette.interSemi(this));
        hClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44);
        hero.addView(hClock);

        TextView hTz = new TextView(this);
        hTz.setText(" " + city.tzLabel);
        hTz.setTextColor(p.muted);
        hTz.setTypeface(ThemePalette.interSemi(this));
        hTz.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        hTz.setPadding(ThemePalette.dp(this, 4), ThemePalette.dp(this, 14), 0, 0);
        hero.addView(hTz);
        root.addView(hero);

        // === 3x2 GIANT PRAYER CARDS ===
        String[] titles = {"Subuh", "Terbit (Syuruq)", "Dzuhur", "Ashar", "Maghrib", "Isya"};
        int[] times = sched.allSixMinutes();
        String[] notes = {
                "Imsak " + PrayerTimes.formatHm(sched.imsakMin) + " " + city.tzLabel,
                "Awal waktu Dhuha ±25 mnt setelahnya",
                "Waktu siang · " + city.tzLabel,
                "Mazhab Syafi'i · " + city.tzLabel,
                "Waktu petang · " + city.tzLabel,
                "Waktu malam · " + city.tzLabel
        };

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (r == 0) rLp.bottomMargin = ThemePalette.dp(this, 12);
            row.setLayoutParams(rLp);

            for (int c = 0; c < 3; c++) {
                int idx = r * 3 + c;
                boolean isNext = (idx == np.indexInSix);
                boolean isSunrise = (idx == 1);

                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setBackground(ThemePalette.box(
                        isNext ? p.surfaceFocus : p.surface,
                        isNext ? p.accent : p.border,
                        isNext ? ThemePalette.dp(this, 2.2f) : ThemePalette.dp(this, 1),
                        ThemePalette.dp(this, isNext ? 12 : 10)));
                card.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 14),
                        ThemePalette.dp(this, 16), ThemePalette.dp(this, 14));
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c > 0) cLp.leftMargin = ThemePalette.dp(this, 12);
                card.setLayoutParams(cLp);

                if (isNext) {
                    View aBar = new View(this);
                    aBar.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(this, 2)));
                    LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(
                            ThemePalette.dp(this, 4), ViewGroup.LayoutParams.MATCH_PARENT);
                    abLp.rightMargin = ThemePalette.dp(this, 12);
                    aBar.setLayoutParams(abLp);
                    card.addView(aBar);
                }

                LinearLayout inner = new LinearLayout(this);
                inner.setOrientation(LinearLayout.VERTICAL);
                inner.setGravity(Gravity.CENTER_VERTICAL);

                if (isNext) {
                    TextView b = new TextView(this);
                    b.setText("BERIKUTNYA");
                    b.setTextColor(p.accent);
                    b.setTypeface(ThemePalette.interSemi(this));
                    b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
                    inner.addView(b);
                }

                TextView tName = new TextView(this);
                tName.setText(titles[idx]);
                tName.setTextColor(isNext ? p.arabicActive : p.title);
                tName.setTypeface(ThemePalette.interSemi(this));
                tName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
                inner.addView(tName);

                TextView tTime = new TextView(this);
                tTime.setText(PrayerTimes.formatHm(times[idx]));
                tTime.setTextColor(isNext ? p.accent : (isSunrise ? p.gold : p.title));
                tTime.setTypeface(ThemePalette.interSemi(this));
                tTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
                tTime.setPadding(0, ThemePalette.dp(this, 2), 0, ThemePalette.dp(this, 2));
                inner.addView(tTime);

                TextView tNote = new TextView(this);
                tNote.setText(notes[idx]);
                tNote.setTextColor(isNext ? p.body : p.muted);
                tNote.setTypeface(ThemePalette.inter(this));
                tNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                inner.addView(tNote);

                card.addView(inner);
                row.addView(card);
            }
            grid.addView(row);
        }
        root.addView(grid);

        // Footer
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(0, ThemePalette.dp(this, 10), 0, 0);
        TextView fL = new TextView(this);
        fL.setText("Perhitungan: Standar Kemenag RI (Subuh 20° · Isya 18° · Ihtiyat +2 menit) · 100% Offline");
        fL.setTextColor(p.muted);
        fL.setTypeface(ThemePalette.inter(this));
        fL.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        fL.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        footer.addView(fL);

        TextView fR = new TextView(this);
        fR.setText("OK  Ubah Kota     ·     Kembali  Menu Utama");
        fR.setTextColor(p.accent);
        fR.setTypeface(ThemePalette.inter(this));
        fR.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        footer.addView(fR);
        root.addView(footer);

        setContentView(root);
        btnCity.post(btnCity::requestFocus);
    }

    private void showCityPicker() {
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout backdrop = new FrameLayout(this);
        backdrop.setBackgroundColor(p.modalOverlay);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ThemePalette.box(p.modalCard, p.borderAccent, ThemePalette.dp(this, 1), ThemePalette.dp(this, 14)));
        int pad = ThemePalette.dp(this, 20);
        card.setPadding(pad, pad, pad, pad);
        card.setLayoutParams(new FrameLayout.LayoutParams(
                ThemePalette.dp(this, 680), ThemePalette.dp(this, 440), Gravity.CENTER));

        TextView title = new TextView(this);
        title.setText("Pilih Kota Jadwal Sholat (59 Kota Indonesia)");
        title.setTextColor(p.title);
        title.setTypeface(ThemePalette.interSemi(this));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        title.setPadding(0, 0, 0, ThemePalette.dp(this, 10));
        card.addView(title);

        RecyclerView rv = new RecyclerView(this);
        rv.setLayoutManager(new GridLayoutManager(this, 3));
        rv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        int currentIdx = prefs.getCityIndex();
        rv.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                LinearLayout item = new LinearLayout(parent.getContext());
                item.setOrientation(LinearLayout.VERTICAL);
                item.setFocusable(true);
                item.setFocusableInTouchMode(true);
                item.setClickable(true);
                item.setPadding(ThemePalette.dp(parent.getContext(), 12), ThemePalette.dp(parent.getContext(), 10),
                        ThemePalette.dp(parent.getContext(), 12), ThemePalette.dp(parent.getContext(), 10));
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                int m = ThemePalette.dp(parent.getContext(), 4);
                lp.setMargins(m, m, m, m);
                item.setLayoutParams(lp);

                TextView n = new TextView(parent.getContext());
                n.setId(android.R.id.text1);
                n.setTypeface(ThemePalette.interSemi(parent.getContext()));
                n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                item.addView(n);

                TextView r = new TextView(parent.getContext());
                r.setId(android.R.id.text2);
                r.setTypeface(ThemePalette.inter(parent.getContext()));
                r.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
                item.addView(r);
                return new RecyclerView.ViewHolder(item) {};
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int pos) {
                IndonesianCities.City c = IndonesianCities.ALL[pos];
                boolean selected = (pos == currentIdx);
                holder.itemView.setBackground(ThemePalette.focusableCard(PrayerActivity.this,
                        selected ? p.emeraldDeep : p.surfaceSoft,
                        selected ? p.accent : p.border,
                        p.surfaceFocus, p.accent, 10));
                TextView n = holder.itemView.findViewById(android.R.id.text1);
                TextView r = holder.itemView.findViewById(android.R.id.text2);
                n.setText(c.name);
                n.setTextColor(selected ? p.accent : p.title);
                r.setText(c.region + " · " + c.tzLabel);
                r.setTextColor(p.muted);
                holder.itemView.setOnClickListener(v -> {
                    prefs.setCityIndex(pos);
                    dialog.dismiss();
                    buildUi();
                });
            }

            @Override
            public int getItemCount() { return IndonesianCities.ALL.length; }
        });
        card.addView(rv);

        backdrop.addView(card);
        dialog.setContentView(backdrop);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        dialog.show();
        rv.scrollToPosition(currentIdx);
        rv.post(() -> {
            RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(currentIdx);
            if (vh != null) vh.itemView.requestFocus();
        });
    }

    private TextView makePill(ThemePalette p, String label, int fill, int textColor, int stroke) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(textColor);
        tv.setTypeface(ThemePalette.interSemi(this));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setGravity(Gravity.CENTER);
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setBackground(ThemePalette.focusablePill(this, fill, stroke, p.surfaceFocus, p.accent));
        tv.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 7),
                ThemePalette.dp(this, 14), ThemePalette.dp(this, 7));
        return tv;
    }
}
