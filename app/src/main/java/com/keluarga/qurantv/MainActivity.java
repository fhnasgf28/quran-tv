package com.keluarga.qurantv;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Locale;

/**
 * Screen 01: Menu Utama (5 Menu Familiar — TV 43").
 * Left: BACA QUR'AN, TERAKHIR BACA, PENCARIAN, JADWAL SHOLAT, PENGATURAN.
 * Right: Mushaf Calligraphy Greeting + Live Next Prayer Times Card (100% Offline Kemenag RI).
 */
public final class MainActivity extends Activity {
    private Prefs prefs;
    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private TextView tvClock;
    private TextView tvDate;
    private TextView tvLastReadIcon;
    private TextView tvLastReadSub;
    private TextView tvSettingsSub;
    private TextView tvPrayerMenuIcon;
    private TextView tvPrayerMenuSub;
    private TextView tvNextPrayerTag;
    private TextView tvNextPrayerName;
    private TextView tvNextPrayerTime;
    private TextView tvNextPrayerCountdown;
    private LinearLayout prayerMiniRow;
    private boolean builtDarkMode;
    private View firstMenuCard;
    private Dialog activeDialog;

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            refreshDynamicInfo();
            clockHandler.postDelayed(this, 15_000L);
        }
    };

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
            refreshDynamicInfo();
        }
        clockHandler.removeCallbacks(clockTick);
        clockHandler.post(clockTick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        clockHandler.removeCallbacks(clockTick);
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
        int vPad = ThemePalette.dp(this, 22);
        root.setPadding(hPad, vPad, hPad, ThemePalette.dp(this, 16));

        // === TOP BAR ===
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 38));
        topLp.bottomMargin = ThemePalette.dp(this, 16);
        topBar.setLayoutParams(topLp);

        TextView mark = new TextView(this);
        mark.setText("قرآن");
        mark.setTextColor(p.accent);
        mark.setTypeface(ThemePalette.arefBold(this));
        mark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(ThemePalette.box(p.emeraldDeep, p.borderAccent, ThemePalette.dp(this, 1), ThemePalette.dp(this, 8)));
        mark.setLayoutParams(new LinearLayout.LayoutParams(ThemePalette.dp(this, 34), ThemePalette.dp(this, 32)));
        topBar.addView(mark);

        LinearLayout brandCol = new LinearLayout(this);
        brandCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bLp.leftMargin = ThemePalette.dp(this, 10);
        brandCol.setLayoutParams(bLp);

        TextView appTitle = new TextView(this);
        appTitle.setText("Al-Qur'an TV");
        appTitle.setTextColor(p.title);
        appTitle.setTypeface(ThemePalette.interSemi(this));
        appTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        brandCol.addView(appTitle);

        TextView appSub = new TextView(this);
        appSub.setText("Mushaf Standar Indonesia · Doa & Wirid · Layar 43\"");
        appSub.setTextColor(p.muted);
        appSub.setTypeface(ThemePalette.inter(this));
        appSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        brandCol.addView(appSub);
        topBar.addView(brandCol);

        tvDate = new TextView(this);
        tvDate.setTextColor(p.muted);
        tvDate.setTypeface(ThemePalette.inter(this));
        tvDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.rightMargin = ThemePalette.dp(this, 14);
        tvDate.setLayoutParams(dLp);
        topBar.addView(tvDate);

        tvClock = new TextView(this);
        tvClock.setTextColor(p.title);
        tvClock.setTypeface(ThemePalette.interSemi(this));
        tvClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        topBar.addView(tvClock);

        root.addView(topBar);

        // === MAIN TWO-COLUMN CONTENT ===
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // LEFT COLUMN: 5 Familiar Menu Cards
        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.25f);
        leftLp.rightMargin = ThemePalette.dp(this, 18);
        leftCol.setLayoutParams(leftLp);

        // 1. BACA QUR'AN
        firstMenuCard = buildMainMenuCard(p, "قرآن", true, "BACA QUR'AN",
                "114 Surah · 30 Juz · Font LPMQ Isep Misbah Kemenag", "Buka →", false,
                v -> startActivity(new Intent(this, SurahListActivity.class)));
        leftCol.addView(firstMenuCard);

        // 2. TERAKHIR BACA
        MenuCardParts lastParts = new MenuCardParts();
        View cardLast = buildMainMenuCardWithParts(p, "1", false, "TERAKHIR BACA",
                "", "Lanjut →", true, lastParts,
                v -> openLastRead());
        tvLastReadIcon = lastParts.icon;
        tvLastReadSub = lastParts.sub;
        leftCol.addView(cardLast);

        // 3. DOA & WIRID (321+ Doa Harian, Shalat Sunnah, Wirid & Tahlil + Cari Suara)
        int doaCount = DoaRepo.count(this);
        String doaSub = (doaCount > 0 ? doaCount : 300)
                + " Doa Harian, Shalat Sunnah, Wirid & Tahlil · Cari Suara";
        View cardDoa = buildMainMenuCard(p, "دعاء", true, "DOA & WIRID",
                doaSub, "Buka →", false,
                v -> startActivity(new Intent(this, DoaListActivity.class)));
        leftCol.addView(cardDoa);

        // 4. PENCARIAN QUR'AN
        View cardSearch = buildMainMenuCard(p, "Cari", false, "PENCARIAN QUR'AN",
                "Cari nama surah, nomor ayat, atau pilih Juz 1–30", null, false,
                v -> startActivity(new Intent(this, SearchActivity.class)));
        leftCol.addView(cardSearch);

        // 4. JADWAL SHOLAT
        MenuCardParts prayerParts = new MenuCardParts();
        View cardPrayer = buildMainMenuCardWithParts(p, "04:18", false, "JADWAL SHOLAT",
                "Waktu sholat hari ini (Kemenag RI · 100% Offline)", null, false, prayerParts,
                v -> startActivity(new Intent(this, PrayerActivity.class)));
        tvPrayerMenuIcon = prayerParts.icon;
        tvPrayerMenuSub = prayerParts.sub;
        leftCol.addView(cardPrayer);

        // 5. PENGATURAN
        MenuCardParts setParts = new MenuCardParts();
        View cardSettings = buildMainMenuCardWithParts(p, "A+", false, "PENGATURAN",
                "", null, false, setParts,
                v -> SettingsDialog.show(this, prefs, () -> {
                    if (builtDarkMode != prefs.isDarkMode()) {
                        buildUi();
                    } else {
                        refreshDynamicInfo();
                    }
                }));
        tvSettingsSub = setParts.sub;
        ((LinearLayout.LayoutParams) cardSettings.getLayoutParams()).bottomMargin = 0;
        leftCol.addView(cardSettings);

        body.addView(leftCol);

        // RIGHT COLUMN: Calligraphy Greeting + Next Prayer Summary
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        // Top Card: Mushaf Greeting
        LinearLayout greetCard = new LinearLayout(this);
        greetCard.setOrientation(LinearLayout.VERTICAL);
        greetCard.setGravity(Gravity.CENTER);
        greetCard.setBackground(ThemePalette.box(p.emeraldDeep, p.borderAccent, ThemePalette.dp(this, 1), ThemePalette.dp(this, 12)));
        greetCard.setPadding(ThemePalette.dp(this, 18), ThemePalette.dp(this, 14),
                ThemePalette.dp(this, 18), ThemePalette.dp(this, 14));
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.05f);
        gLp.bottomMargin = ThemePalette.dp(this, 12);
        greetCard.setLayoutParams(gLp);

        TextView callig = new TextView(this);
        callig.setText("الْقُرْآنُ الْكَرِيمُ");
        callig.setTextColor(p.gold);
        callig.setTypeface(ThemePalette.arefBold(this));
        callig.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
        callig.setGravity(Gravity.CENTER);
        greetCard.addView(callig);

        View div = new View(this);
        div.setBackgroundColor(p.borderAccent);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(ThemePalette.dp(this, 140), ThemePalette.dp(this, 1));
        divLp.topMargin = ThemePalette.dp(this, 6);
        divLp.bottomMargin = ThemePalette.dp(this, 10);
        div.setLayoutParams(divLp);
        greetCard.addView(div);

        TextView verseAr = new TextView(this);
        verseAr.setText("إِنَّ هَٰذَا الْقُرْآنَ يَهْدِي لِلَّتِي هِيَ أَقْوَمُ");
        verseAr.setTextColor(p.arabicActive);
        verseAr.setTypeface(ThemePalette.lpmq(this));
        verseAr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        verseAr.setGravity(Gravity.CENTER);
        greetCard.addView(verseAr);

        TextView verseTr = new TextView(this);
        verseTr.setText("\"Sungguh, Al-Qur'an ini memberi petunjuk ke jalan yang paling lurus.\"");
        verseTr.setTextColor(p.body);
        verseTr.setTypeface(ThemePalette.inter(this));
        verseTr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        verseTr.setGravity(Gravity.CENTER);
        verseTr.setPadding(0, ThemePalette.dp(this, 8), 0, ThemePalette.dp(this, 4));
        greetCard.addView(verseTr);

        TextView verseRef = new TextView(this);
        verseRef.setText("QS. Al-Isra' · Ayat 9");
        verseRef.setTextColor(p.latin);
        verseRef.setTypeface(ThemePalette.interSemi(this));
        verseRef.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        verseRef.setGravity(Gravity.CENTER);
        greetCard.addView(verseRef);

        rightCol.addView(greetCard);

        // Bottom Card: Prayer Summary
        LinearLayout prayerCard = new LinearLayout(this);
        prayerCard.setOrientation(LinearLayout.VERTICAL);
        prayerCard.setBackground(ThemePalette.box(p.surface, p.border, ThemePalette.dp(this, 1), ThemePalette.dp(this, 12)));
        prayerCard.setPadding(ThemePalette.dp(this, 18), ThemePalette.dp(this, 14),
                ThemePalette.dp(this, 18), ThemePalette.dp(this, 12));
        prayerCard.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        tvNextPrayerTag = new TextView(this);
        tvNextPrayerTag.setTextColor(p.gold);
        tvNextPrayerTag.setTypeface(ThemePalette.interSemi(this));
        tvNextPrayerTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        prayerCard.addView(tvNextPrayerTag);

        LinearLayout npRow = new LinearLayout(this);
        npRow.setOrientation(LinearLayout.HORIZONTAL);
        npRow.setGravity(Gravity.CENTER_VERTICAL);
        npRow.setPadding(0, ThemePalette.dp(this, 2), 0, 0);

        tvNextPrayerName = new TextView(this);
        tvNextPrayerName.setTextColor(p.title);
        tvNextPrayerName.setTypeface(ThemePalette.interSemi(this));
        tvNextPrayerName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        tvNextPrayerName.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        npRow.addView(tvNextPrayerName);

        tvNextPrayerTime = new TextView(this);
        tvNextPrayerTime.setTextColor(p.accent);
        tvNextPrayerTime.setTypeface(ThemePalette.interSemi(this));
        tvNextPrayerTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25);
        npRow.addView(tvNextPrayerTime);
        prayerCard.addView(npRow);

        tvNextPrayerCountdown = new TextView(this);
        tvNextPrayerCountdown.setTextColor(p.muted);
        tvNextPrayerCountdown.setTypeface(ThemePalette.inter(this));
        tvNextPrayerCountdown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvNextPrayerCountdown.setPadding(0, ThemePalette.dp(this, 2), 0, ThemePalette.dp(this, 10));
        prayerCard.addView(tvNextPrayerCountdown);

        prayerMiniRow = new LinearLayout(this);
        prayerMiniRow.setOrientation(LinearLayout.HORIZONTAL);
        prayerMiniRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        prayerCard.addView(prayerMiniRow);

        TextView pFoot = new TextView(this);
        pFoot.setText("Standar Kemenag RI · 100% Offline tanpa internet");
        pFoot.setTextColor(p.muted);
        pFoot.setTypeface(ThemePalette.inter(this));
        pFoot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        pFoot.setPadding(0, ThemePalette.dp(this, 8), 0, 0);
        prayerCard.addView(pFoot);

        rightCol.addView(prayerCard);
        body.addView(rightCol);
        root.addView(body);

        // === FOOTER REMOTE HINTS ===
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 22));
        fLp.topMargin = ThemePalette.dp(this, 12);
        footer.setLayoutParams(fLp);

        TextView hintL = new TextView(this);
        hintL.setText("▲ ▼  Pilih Menu     ·     OK  Buka     ·     Kembali  Keluar ke Beranda TV");
        hintL.setTextColor(p.muted);
        hintL.setTypeface(ThemePalette.inter(this));
        hintL.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        hintL.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        footer.addView(hintL);

        TextView hintR = new TextView(this);
        hintR.setText("100% Offline  ·  Bebas Iklan  ·  LPMQ Isep Misbah");
        hintR.setTextColor(p.accent);
        hintR.setTypeface(ThemePalette.inter(this));
        hintR.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        footer.addView(hintR);
        root.addView(footer);

        setContentView(root);
        refreshDynamicInfo();
        firstMenuCard.post(firstMenuCard::requestFocus);
    }

    private static final class MenuCardParts {
        TextView icon;
        TextView sub;
    }

    private View buildMainMenuCard(ThemePalette p, String iconText, boolean arabicIcon,
                                   String titleText, String subText, String badgeText,
                                   boolean goldSub, View.OnClickListener onClick) {
        return buildMainMenuCardWithParts(p, iconText, arabicIcon, titleText, subText, badgeText,
                goldSub, new MenuCardParts(), onClick);
    }

    private View buildMainMenuCardWithParts(ThemePalette p, String iconText, boolean arabicIcon,
                                            String titleText, String subText, String badgeText,
                                            boolean goldSub, MenuCardParts out, View.OnClickListener onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        card.setClickable(true);
        card.setBackground(ThemePalette.focusableCard(this, p.surface, p.border, p.surfaceFocus, p.accent, 11));
        card.setPadding(ThemePalette.dp(this, 10), ThemePalette.dp(this, 6),
                ThemePalette.dp(this, 16), ThemePalette.dp(this, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.bottomMargin = ThemePalette.dp(this, 7);
        card.setLayoutParams(lp);

        // Left focus accent indicator bar (visible on focus!)
        View accentBar = new View(this);
        accentBar.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(this, 2)));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ThemePalette.dp(this, 4), ThemePalette.dp(this, 40));
        barLp.rightMargin = ThemePalette.dp(this, 10);
        accentBar.setLayoutParams(barLp);
        accentBar.setVisibility(View.INVISIBLE);
        card.addView(accentBar);

        TextView icon = new TextView(this);
        icon.setText(iconText);
        icon.setTextColor(arabicIcon ? p.accent : p.gold);
        icon.setTypeface(arabicIcon ? ThemePalette.arefBold(this) : ThemePalette.interSemi(this));
        icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, arabicIcon ? 17 : 12);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(ThemePalette.box(p.badgeBg, p.badgeBorder, ThemePalette.dp(this, 1), ThemePalette.dp(this, 10)));
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(ThemePalette.dp(this, 38), ThemePalette.dp(this, 38));
        icLp.rightMargin = ThemePalette.dp(this, 14);
        icon.setLayoutParams(icLp);
        card.addView(icon);
        out.icon = icon;

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(p.title);
        title.setTypeface(ThemePalette.interSemi(this));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        textCol.addView(title);

        TextView sub = new TextView(this);
        sub.setText(subText);
        sub.setTextColor(goldSub ? p.gold : p.muted);
        sub.setTypeface(goldSub ? ThemePalette.interSemi(this) : ThemePalette.inter(this));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        sub.setSingleLine(true);
        textCol.addView(sub);
        out.sub = sub;
        card.addView(textCol);

        TextView badge = null;
        if (badgeText != null) {
            badge = new TextView(this);
            badge.setText(badgeText);
            badge.setTextColor(goldSub ? p.gold : p.accent);
            badge.setTypeface(ThemePalette.interSemi(this));
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(ThemePalette.box(p.badgeBg, p.borderAccent, ThemePalette.dp(this, 1), ThemePalette.dp(this, 12)));
            badge.setPadding(ThemePalette.dp(this, 12), ThemePalette.dp(this, 5),
                    ThemePalette.dp(this, 12), ThemePalette.dp(this, 5));
            card.addView(badge);
        }

        final TextView finalBadge = badge;
        card.setOnFocusChangeListener((v, hasFocus) -> {
            accentBar.setVisibility(hasFocus ? View.VISIBLE : View.INVISIBLE);
            if (hasFocus) {
                icon.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(this, 10)));
                icon.setTextColor(p.accentTextOn);
                if (finalBadge != null) {
                    finalBadge.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(this, 12)));
                    finalBadge.setTextColor(p.accentTextOn);
                }
            } else {
                icon.setBackground(ThemePalette.box(p.badgeBg, p.badgeBorder, ThemePalette.dp(this, 1), ThemePalette.dp(this, 10)));
                icon.setTextColor(arabicIcon ? p.accent : p.gold);
                if (finalBadge != null) {
                    finalBadge.setBackground(ThemePalette.box(p.badgeBg, p.borderAccent, ThemePalette.dp(this, 1), ThemePalette.dp(this, 12)));
                    finalBadge.setTextColor(goldSub ? p.gold : p.accent);
                }
            }
        });

        card.setOnClickListener(onClick);
        return card;
    }

    private void openLastRead() {
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        activeDialog = ReaderProfileDialog.showOpenPicker(this, prefs, profile -> {
            Intent i = new Intent(this, ReaderActivity.class);
            i.putExtra(ReaderActivity.EXTRA_SURAH, profile.surah);
            i.putExtra(ReaderActivity.EXTRA_AYAH, profile.ayah);
            i.putExtra(ReaderActivity.EXTRA_PROFILE_ID, profile.id);
            startActivity(i);
        });
        activeDialog.setOnDismissListener(d -> refreshDynamicInfo());
    }

    private void refreshDynamicInfo() {
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());
        Calendar now = Calendar.getInstance();
        IndonesianCities.City city = IndonesianCities.ALL[prefs.getCityIndex()];

        String hijri = PrayerTimes.formatHijriId(now);
        tvDate.setText(PrayerTimes.formatGregorianId(now) + (hijri.isEmpty() ? "" : "  ·  " + hijri));
        tvClock.setText(String.format(Locale.US, "%02d:%02d %s",
                now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), city.tzLabel));

        // Multi-reader Last Read badge & subtitle
        int lastS = prefs.getLastSurah();
        QuranRepo.SurahMeta sm = QuranRepo.getSurah(this, lastS);
        if (tvLastReadIcon != null) {
            tvLastReadIcon.setText(String.valueOf(sm.number));
        }
        tvLastReadSub.setText(ReaderProfileDialog.formatMainSummary(this, prefs));

        // Settings subtitle
        String themeLabel = prefs.isDarkMode() ? "Gelap Zamrud" : "Kertas Mushaf";
        tvSettingsSub.setText("Huruf " + prefs.getArabicSizePx() + "px · Gulir "
                + Prefs.speedShortLabel(prefs.getAutoScrollSpeed()) + " · " + themeLabel);

        // Prayer times
        PrayerTimes.DaySchedule sched = PrayerTimes.calculateToday(city);
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        PrayerTimes.NextPrayer np = PrayerTimes.getNextPrayer(sched, nowMin);

        tvPrayerMenuIcon.setText(PrayerTimes.formatHm(np.timeMinutes));
        tvPrayerMenuSub.setText("Berikutnya " + np.name + " " + PrayerTimes.formatHm(np.timeMinutes)
                + " " + city.tzLabel + " · " + city.name);

        tvNextPrayerTag.setText("WAKTU SHOLAT BERIKUTNYA · " + city.name.toUpperCase(Locale.ROOT) + " (" + city.tzLabel + ")");
        tvNextPrayerName.setText(np.name);
        tvNextPrayerTime.setText(PrayerTimes.formatHm(np.timeMinutes) + " " + city.tzLabel);
        tvNextPrayerCountdown.setText(PrayerTimes.formatRemaining(np.minutesRemaining)
                + "  ·  Imsak " + PrayerTimes.formatHm(sched.imsakMin) + " " + city.tzLabel);

        prayerMiniRow.removeAllViews();
        String[] labels = {"Subuh", "Dzuhur", "Ashar", "Maghrib", "Isya"};
        int[] times = sched.mainFiveMinutes();
        int[] mapToSix = {0, 2, 3, 4, 5};
        for (int i = 0; i < 5; i++) {
            boolean active = (mapToSix[i] == np.indexInSix);
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setBackground(ThemePalette.box(
                    active ? p.surfaceFocus : p.surfaceSoft,
                    active ? p.accent : p.border,
                    active ? ThemePalette.dp(this, 1.5f) : ThemePalette.dp(this, 1),
                    ThemePalette.dp(this, 8)));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) clp.leftMargin = ThemePalette.dp(this, 6);
            cell.setLayoutParams(clp);
            cell.setPadding(ThemePalette.dp(this, 4), ThemePalette.dp(this, 6),
                    ThemePalette.dp(this, 4), ThemePalette.dp(this, 6));

            TextView l = new TextView(this);
            l.setText(labels[i]);
            l.setTextColor(active ? p.accent : p.muted);
            l.setTypeface(active ? ThemePalette.interSemi(this) : ThemePalette.inter(this));
            l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            l.setGravity(Gravity.CENTER);
            cell.addView(l);

            TextView t = new TextView(this);
            t.setText(PrayerTimes.formatHm(times[i]));
            t.setTextColor(active ? p.title : p.body);
            t.setTypeface(ThemePalette.interSemi(this));
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, ThemePalette.dp(this, 3), 0, 0);
            cell.addView(t);

            prayerMiniRow.addView(cell);
        }
    }
}
