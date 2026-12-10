package com.keluarga.qurantv;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

/**
 * Screens 03, 04, 05 & 07:
 * - Eye-comfort Arabic Quran Reader (LPMQ Isep Misbah 64/76/92px + native rosette ۝١).
 * - Smooth 60fps Choreographer Auto-Scroll with distraction-free minimal header & live speed control.
 * - OK Verse Action Menu ("Simpan sebagai Terakhir Dibaca", Auto-Scroll, Bookmark, Jump Ayah, Settings).
 */
public final class ReaderActivity extends Activity {
    public static final String EXTRA_SURAH = "surah";
    public static final String EXTRA_AYAH = "ayah";
    public static final String EXTRA_PROFILE_ID = "profile_id";

    private Prefs prefs;
    private int surahNumber = 1;
    private int initialAyah = 1;
    private int currentAyah = 1;
    private String activeProfileId = null;
    private QuranRepo.SurahMeta surahMeta;
    private List<QuranRepo.Ayah> ayahs;

    private LinearLayout normalTopBar;
    private LinearLayout autoScrollTopBar;
    private LinearLayout normalBottomBar;
    private LinearLayout autoScrollBottomBar;
    private TextView tvSurahMeta;
    private TextView tvAutoScrollPillBtn;
    private TextView tvAutoScrollStatusPill;
    private TextView tvProgressLeft;
    private TextView tvContinueHint;
    private TextView tvToastBanner;
    private Dialog activeDialog;
    private View asProgressFill;
    private View asProgressTrack;
    private TextView[] asSpeedPills = new TextView[3];
    private RecyclerView recycler;
    private LinearLayoutManager layoutManager;
    private VerseAdapter adapter;

    private boolean autoScrolling = false;
    private long lastFrameNs = 0L;
    private float pendingScrollPx = 0f;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable hideToastTask = () -> {
        if (tvToastBanner != null) tvToastBanner.setVisibility(View.GONE);
    };

    private final Choreographer.FrameCallback scrollFrameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!autoScrolling) return;
            if (lastFrameNs != 0L) {
                float dt = (frameTimeNanos - lastFrameNs) / 1_000_000_000f;
                if (dt > 0f && dt < 0.25f) {
                    float pxPerSec = Prefs.scrollDpPerSecond(prefs.getAutoScrollSpeed())
                            * getResources().getDisplayMetrics().density;
                    pendingScrollPx += dt * pxPerSec;
                    int step = (int) pendingScrollPx;
                    if (step >= 1) {
                        pendingScrollPx -= step;
                        if (recycler.canScrollVertically(1)) {
                            recycler.scrollBy(0, step);
                            updateCurrentAyahFromViewport();
                            updateAutoScrollProgress();
                        } else {
                            // Reached end of surah peacefully
                            setAutoScroll(false);
                            showBanner("Selesai QS. " + surahMeta.latin + " · Gulir otomatis berhenti");
                            return;
                        }
                    }
                }
            }
            lastFrameNs = frameTimeNanos;
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ThemePalette.initFonts(this);
        prefs = new Prefs(this);

        surahNumber = Math.max(1, Math.min(114, getIntent().getIntExtra(EXTRA_SURAH, 1)));
        initialAyah = Math.max(1, getIntent().getIntExtra(EXTRA_AYAH, 1));
        activeProfileId = getIntent().getStringExtra(EXTRA_PROFILE_ID);
        if (activeProfileId != null && !activeProfileId.isEmpty()) {
            prefs.setActiveProfileId(activeProfileId);
        }
        currentAyah = initialAyah;

        loadSurahAndBuildUi(initialAyah);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (autoScrolling) {
            setAutoScroll(false);
        }
        prefs.saveLastReadAutoFallback(surahNumber, currentAyah);
    }

    @Override
    protected void onDestroy() {
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        activeDialog = null;
        super.onDestroy();
    }

    private void loadSurahAndBuildUi(int targetAyah) {
        surahMeta = QuranRepo.getSurah(this, surahNumber);
        ayahs = QuranRepo.getAyahs(this, surahNumber);
        currentAyah = Math.max(1, Math.min(surahMeta.ayahCount, targetAyah));
        buildUi(currentAyah);
    }

    private void buildUi(int scrollToAyah) {
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());

        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(p.canvas);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int hPad = ThemePalette.dp(this, 36);
        root.setPadding(hPad, ThemePalette.dp(this, 16), hPad, ThemePalette.dp(this, 12));

        // === NORMAL READER TOP BAR (Screen 03 / 07) ===
        normalTopBar = new LinearLayout(this);
        normalTopBar.setOrientation(LinearLayout.HORIZONTAL);
        normalTopBar.setGravity(Gravity.CENTER_VERTICAL);
        normalTopBar.setBackground(ThemePalette.box(p.surface, p.border, ThemePalette.dp(this, 1), ThemePalette.dp(this, 10)));
        normalTopBar.setPadding(ThemePalette.dp(this, 10), ThemePalette.dp(this, 6),
                ThemePalette.dp(this, 10), ThemePalette.dp(this, 6));
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.bottomMargin = ThemePalette.dp(this, 8);
        normalTopBar.setMinimumHeight(ThemePalette.dp(this, 46));
        normalTopBar.setLayoutParams(topLp);

        TextView btnBack = makePill(p, "← Daftar Surah", p.surfaceSoft, p.title, p.border);
        btnBack.setOnClickListener(v -> finish());
        normalTopBar.addView(btnBack);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.leftMargin = ThemePalette.dp(this, 12);
        titleCol.setLayoutParams(tcLp);

        TextView tvSurahTitle = new TextView(this);
        tvSurahTitle.setText("QS. " + surahMeta.number + " · " + surahMeta.latin);
        tvSurahTitle.setTextColor(p.title);
        tvSurahTitle.setTypeface(ThemePalette.interSemi(this));
        tvSurahTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tvSurahTitle.setSingleLine(true);
        titleCol.addView(tvSurahTitle);

        tvSurahMeta = new TextView(this);
        int juz = QuranRepo.getJuzFor(this, surahNumber, currentAyah);
        tvSurahMeta.setTextColor(p.muted);
        tvSurahMeta.setTypeface(ThemePalette.inter(this));
        tvSurahMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        tvSurahMeta.setSingleLine(true);
        titleCol.addView(tvSurahMeta);
        updateSurahMetaLabel();
        normalTopBar.addView(titleCol);

        // Primary Auto-Scroll pill
        tvAutoScrollPillBtn = makePill(p, "▶ Gulir Otomatis · " + Prefs.speedShortLabel(prefs.getAutoScrollSpeed()),
                p.accent, p.accentTextOn, Color.TRANSPARENT);
        tvAutoScrollPillBtn.setOnClickListener(v -> setAutoScroll(!autoScrolling));
        normalTopBar.addView(tvAutoScrollPillBtn);

        // Font size quick cycle pill
        TextView btnSize = makePill(p, "A- / A+  " + prefs.getArabicSizePx() + "px",
                p.surfaceSoft, p.gold, p.border);
        addLeftMargin(btnSize, 6);
        btnSize.setOnClickListener(v -> {
            int cur = prefs.getArabicSizePx();
            int next = cur == Prefs.SIZE_MEDIUM ? Prefs.SIZE_LARGE
                    : (cur == Prefs.SIZE_LARGE ? Prefs.SIZE_XLARGE : Prefs.SIZE_MEDIUM);
            prefs.setArabicSizePx(next);
            buildUi(currentAyah);
            showBanner("Ukuran Huruf Arab: " + next + " px");
        });
        normalTopBar.addView(btnSize);

        // Theme switch pill
        TextView btnTheme = makePill(p, prefs.isDarkMode() ? "Kertas Mushaf" : "Mode Gelap",
                p.surfaceSoft, p.body, p.border);
        addLeftMargin(btnTheme, 6);
        btnTheme.setOnClickListener(v -> {
            prefs.setDarkMode(!prefs.isDarkMode());
            buildUi(currentAyah);
        });
        normalTopBar.addView(btnTheme);

        // Settings modal pill
        TextView btnSet = makePill(p, "Tampilan", p.primary, Color.parseColor("#F5F2EA"), Color.TRANSPARENT);
        addLeftMargin(btnSet, 6);
        btnSet.setOnClickListener(v -> openSettings());
        normalTopBar.addView(btnSet);

        root.addView(normalTopBar);

        // === AUTO-SCROLL MINIMAL DISTRACTION-FREE HEADER (Screen 04) ===
        autoScrollTopBar = new LinearLayout(this);
        autoScrollTopBar.setOrientation(LinearLayout.HORIZONTAL);
        autoScrollTopBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams asTopLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 26));
        asTopLp.bottomMargin = ThemePalette.dp(this, 6);
        autoScrollTopBar.setLayoutParams(asTopLp);
        autoScrollTopBar.setVisibility(View.GONE);

        TextView asInfo = new TextView(this);
        asInfo.setText("QS. " + surahMeta.number + " · " + surahMeta.latin + "   ·   Juz " + juz);
        asInfo.setTextColor(p.muted);
        asInfo.setTypeface(ThemePalette.interSemi(this));
        asInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        asInfo.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        autoScrollTopBar.addView(asInfo);

        tvAutoScrollStatusPill = new TextView(this);
        tvAutoScrollStatusPill.setText("●  Gulir Otomatis Aktif · " + Prefs.speedLabel(prefs.getAutoScrollSpeed()));
        tvAutoScrollStatusPill.setTextColor(p.accent);
        tvAutoScrollStatusPill.setTypeface(ThemePalette.interSemi(this));
        tvAutoScrollStatusPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tvAutoScrollStatusPill.setBackground(ThemePalette.box(p.emeraldDeep, p.borderAccent, ThemePalette.dp(this, 1), ThemePalette.dp(this, 12)));
        tvAutoScrollStatusPill.setPadding(ThemePalette.dp(this, 12), ThemePalette.dp(this, 4),
                ThemePalette.dp(this, 12), ThemePalette.dp(this, 4));
        autoScrollTopBar.addView(tvAutoScrollStatusPill);
        root.addView(autoScrollTopBar);

        // === VERSE RECYCLERVIEW + LONG-AYAH CONTINUATION HINT ===
        FrameLayout readerWrap = new FrameLayout(this);
        readerWrap.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        recycler = new RecyclerView(this);
        layoutManager = new LinearLayoutManager(this) {
            @Override
            public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent,
                                                         @NonNull View child,
                                                         @NonNull android.graphics.Rect rect,
                                                         boolean immediate,
                                                         boolean focusedChildVisible) {
                int vh = parent.getHeight();
                int margin = ThemePalette.dp(ReaderActivity.this, 12);
                // Never auto-jump past the top of an ayah that is taller than the TV viewport.
                if (vh > 0 && child.getHeight() > vh - 2 * margin) {
                    return false;
                }
                return super.requestChildRectangleOnScreen(parent, child, rect, immediate, focusedChildVisible);
            }
        };
        recycler.setLayoutManager(layoutManager);
        recycler.setItemAnimator(null);
        recycler.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        adapter = new VerseAdapter(p);
        recycler.setAdapter(adapter);
        recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (autoScrolling) {
                    updateCurrentAyahFromViewport();
                    updateAutoScrollProgress();
                } else {
                    updateLongAyahIndicator();
                }
            }
        });
        readerWrap.addView(recycler);

        tvContinueHint = new TextView(this);
        tvContinueHint.setText("▼  Tekan Bawah untuk lanjutan ayat");
        tvContinueHint.setTextColor(p.gold);
        tvContinueHint.setTypeface(ThemePalette.interSemi(this));
        tvContinueHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvContinueHint.setBackground(ThemePalette.box(
                p.emeraldDeep, p.borderAccent, ThemePalette.dp(this, 1), ThemePalette.dp(this, 14)));
        tvContinueHint.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 5),
                ThemePalette.dp(this, 14), ThemePalette.dp(this, 5));
        tvContinueHint.setVisibility(View.GONE);
        FrameLayout.LayoutParams chLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        chLp.rightMargin = ThemePalette.dp(this, 12);
        chLp.bottomMargin = ThemePalette.dp(this, 8);
        readerWrap.addView(tvContinueHint, chLp);

        root.addView(readerWrap);

        // === NORMAL BOTTOM BAR (Screen 03 / 07) ===
        normalBottomBar = new LinearLayout(this);
        normalBottomBar.setOrientation(LinearLayout.HORIZONTAL);
        normalBottomBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 28));
        bLp.topMargin = ThemePalette.dp(this, 6);
        normalBottomBar.setLayoutParams(bLp);

        tvProgressLeft = new TextView(this);
        tvProgressLeft.setTextColor(p.gold);
        tvProgressLeft.setTypeface(ThemePalette.interSemi(this));
        tvProgressLeft.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        normalBottomBar.addView(tvProgressLeft);

        TextView bHint = new TextView(this);
        bHint.setText("▲ ▼ Pindah Ayat   ·   OK Menu Ayat / Simpan   ·   ◀ ▶ Kecepatan   ·   Kembali");
        bHint.setTextColor(p.muted);
        bHint.setTypeface(ThemePalette.inter(this));
        bHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        bHint.setGravity(Gravity.CENTER);
        bHint.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        normalBottomBar.addView(bHint);

        if (surahNumber < 114) {
            QuranRepo.SurahMeta nextMeta = QuranRepo.getSurah(this, surahNumber + 1);
            TextView nextPill = makePill(p, "Berikutnya: " + nextMeta.latin + " →", p.surface, p.accent, p.border);
            nextPill.setOnClickListener(v -> {
                surahNumber++;
                loadSurahAndBuildUi(1);
            });
            normalBottomBar.addView(nextPill);
        }
        root.addView(normalBottomBar);

        // === AUTO-SCROLL BOTTOM BAR (Screen 04) ===
        autoScrollBottomBar = new LinearLayout(this);
        autoScrollBottomBar.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams asbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        asbLp.topMargin = ThemePalette.dp(this, 6);
        autoScrollBottomBar.setLayoutParams(asbLp);
        autoScrollBottomBar.setVisibility(View.GONE);

        FrameLayout trackWrap = new FrameLayout(this);
        trackWrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ThemePalette.dp(this, 3)));
        asProgressTrack = new View(this);
        asProgressTrack.setBackground(ThemePalette.box(p.border, Color.TRANSPARENT, 0, ThemePalette.dp(this, 2)));
        trackWrap.addView(asProgressTrack, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        asProgressFill = new View(this);
        asProgressFill.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(this, 2)));
        trackWrap.addView(asProgressFill, new FrameLayout.LayoutParams(
                ThemePalette.dp(this, 40), ViewGroup.LayoutParams.MATCH_PARENT));
        autoScrollBottomBar.addView(trackWrap);

        LinearLayout asControls = new LinearLayout(this);
        asControls.setOrientation(LinearLayout.HORIZONTAL);
        asControls.setGravity(Gravity.CENTER_VERTICAL);
        asControls.setPadding(0, ThemePalette.dp(this, 7), 0, 0);

        TextView spLabel = new TextView(this);
        spLabel.setText("Kecepatan:");
        spLabel.setTextColor(p.muted);
        spLabel.setTypeface(ThemePalette.inter(this));
        spLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        asControls.addView(spLabel);

        String[] spNames = {"Lambat 0.6×", "Sedang 1.0×", "Cepat 1.5×"};
        for (int i = 0; i < 3; i++) {
            TextView pill = new TextView(this);
            pill.setText(spNames[i]);
            pill.setTypeface(ThemePalette.interSemi(this));
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            pill.setPadding(ThemePalette.dp(this, 10), ThemePalette.dp(this, 4),
                    ThemePalette.dp(this, 10), ThemePalette.dp(this, 4));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.leftMargin = ThemePalette.dp(this, 6);
            pill.setLayoutParams(plp);
            asSpeedPills[i] = pill;
            asControls.addView(pill);
        }

        TextView asHint = new TextView(this);
        asHint.setText("OK  Jeda & Menu Simpan     ·     ◀ ▶  Atur Kecepatan     ·     Kembali  Berhenti");
        asHint.setTextColor(p.body);
        asHint.setTypeface(ThemePalette.inter(this));
        asHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        asHint.setGravity(Gravity.END);
        asHint.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        asControls.addView(asHint);

        autoScrollBottomBar.addView(asControls);
        root.addView(autoScrollBottomBar);
        outer.addView(root);

        // === CALM TOAST BANNER (top-center confirmation when saving Last Read / Bookmark) ===
        tvToastBanner = new TextView(this);
        tvToastBanner.setTextColor(p.accentTextOn);
        tvToastBanner.setTypeface(ThemePalette.interSemi(this));
        tvToastBanner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvToastBanner.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(this, 18)));
        tvToastBanner.setPadding(ThemePalette.dp(this, 20), ThemePalette.dp(this, 10),
                ThemePalette.dp(this, 20), ThemePalette.dp(this, 10));
        tvToastBanner.setVisibility(View.GONE);
        FrameLayout.LayoutParams toastLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        toastLp.topMargin = ThemePalette.dp(this, 66);
        outer.addView(tvToastBanner, toastLp);

        setContentView(outer);
        updateProgressLabel();
        refreshSpeedPills();

        // Jump straight to target ayah and focus it for immediate remote reading
        final int adapterPos = scrollToAyah; // pos 0 = Surah banner, pos 1..N = ayahs
        recycler.post(() -> {
            if (scrollToAyah == 1) {
                layoutManager.scrollToPositionWithOffset(0, 0);
            } else {
                layoutManager.scrollToPositionWithOffset(adapterPos, ThemePalette.dp(this, 16));
            }
            recycler.post(() -> {
                RecyclerView.ViewHolder vh = recycler.findViewHolderForAdapterPosition(adapterPos);
                if (vh != null) {
                    vh.itemView.requestFocus();
                } else {
                    tvAutoScrollPillBtn.requestFocus();
                }
            });
        });
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                setAutoScroll(!autoScrolling);
                return true;
            }
            if (autoScrolling) {
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    int next = Math.min(Prefs.SPEED_FAST, prefs.getAutoScrollSpeed() + 1);
                    prefs.setAutoScrollSpeed(next);
                    refreshSpeedPills();
                    showBanner("Kecepatan Gulir: " + Prefs.speedLabel(next));
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                    int prev = Math.max(Prefs.SPEED_SLOW, prefs.getAutoScrollSpeed() - 1);
                    prefs.setAutoScrollSpeed(prev);
                    refreshSpeedPills();
                    showBanner("Kecepatan Gulir: " + Prefs.speedLabel(prev));
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                    setAutoScroll(false);
                    showVerseActionMenu(currentAyah);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DPAD_UP) {
                    setAutoScroll(false);
                    return true;
                }
            } else if (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_UP) {
                if (handleLongAyahDpad(code, event.getRepeatCount())) {
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private boolean handleLongAyahDpad(int keyCode, int repeatCount) {
        if (recycler == null || layoutManager == null || adapter == null) return false;
        View focused = getCurrentFocus();
        if (focused == null) return false;
        View itemView = recycler.findContainingItemView(focused);
        if (itemView == null) return false;

        int pos = recycler.getChildAdapterPosition(itemView);
        if (pos == RecyclerView.NO_POSITION) return false;

        int viewportH = recycler.getHeight();
        int edgeMargin = ThemePalette.dp(this, 12);
        int tolerance = ThemePalette.dp(this, 8);

        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            LongAyahScrollHelper.Decision d = LongAyahScrollHelper.onDpadDown(
                    itemView.getTop(), itemView.getBottom(), viewportH, edgeMargin, tolerance);
            if (d.action == LongAyahScrollHelper.Action.SCROLL_WITHIN && recycler.canScrollVertically(1)) {
                recycler.stopScroll();
                if (repeatCount > 0) {
                    recycler.scrollBy(0, d.scrollDeltaPx);
                } else {
                    recycler.smoothScrollBy(0, d.scrollDeltaPx);
                }
                recycler.post(this::updateLongAyahIndicator);
                return true;
            }
            int nextPos = pos + 1;
            if (nextPos < adapter.getItemCount()) {
                focusAdapterPosition(nextPos, true);
                return true;
            }
            return false;
        }

        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            LongAyahScrollHelper.Decision d = LongAyahScrollHelper.onDpadUp(
                    itemView.getTop(), itemView.getBottom(), viewportH, edgeMargin, tolerance);
            if (d.action == LongAyahScrollHelper.Action.SCROLL_WITHIN && recycler.canScrollVertically(-1)) {
                recycler.stopScroll();
                if (repeatCount > 0) {
                    recycler.scrollBy(0, d.scrollDeltaPx);
                } else {
                    recycler.smoothScrollBy(0, d.scrollDeltaPx);
                }
                recycler.post(this::updateLongAyahIndicator);
                return true;
            }
            if (pos > 1) {
                focusAdapterPosition(pos - 1, false);
                return true;
            }
            if (pos == 1 && recycler.canScrollVertically(-1)) {
                // Reveal Surah header & Basmalah first before leaving RecyclerView to top bar.
                recycler.stopScroll();
                layoutManager.scrollToPositionWithOffset(0, 0);
                recycler.post(this::updateLongAyahIndicator);
                return true;
            }
            return false;
        }
        return false;
    }

    private void focusAdapterPosition(int targetPos, boolean enteringFromAbove) {
        if (recycler == null || layoutManager == null) return;
        recycler.stopScroll();
        int viewportH = recycler.getHeight();
        int edgeMargin = ThemePalette.dp(this, 12);

        RecyclerView.ViewHolder existing = recycler.findViewHolderForAdapterPosition(targetPos);
        if (existing != null) {
            View v = existing.itemView;
            int h = v.getHeight();
            boolean fitsCompletely = (viewportH > 0 && h <= viewportH - 2 * edgeMargin);
            boolean alreadyVisible = (v.getTop() >= edgeMargin && v.getBottom() <= viewportH - edgeMargin);
            if (!fitsCompletely) {
                int targetTop = LongAyahScrollHelper.targetOffsetForFocus(h, viewportH, edgeMargin, enteringFromAbove);
                int dy = v.getTop() - targetTop;
                if (dy != 0) recycler.scrollBy(0, dy);
            } else if (!alreadyVisible) {
                if (enteringFromAbove && v.getBottom() > viewportH - edgeMargin) {
                    int dy = Math.min(v.getBottom() - (viewportH - edgeMargin), Math.max(0, v.getTop() - edgeMargin));
                    if (dy > 0) recycler.scrollBy(0, dy);
                } else {
                    int dy = v.getTop() - edgeMargin;
                    if (dy != 0) recycler.scrollBy(0, dy);
                }
            }
            v.requestFocus();
            recycler.post(this::updateLongAyahIndicator);
            return;
        }

        layoutManager.scrollToPositionWithOffset(targetPos, edgeMargin);
        recycler.post(() -> {
            RecyclerView.ViewHolder vh = recycler.findViewHolderForAdapterPosition(targetPos);
            if (vh != null) {
                int h = vh.itemView.getHeight();
                if (!enteringFromAbove && viewportH > 0 && h > viewportH - 2 * edgeMargin) {
                    int offset = LongAyahScrollHelper.targetOffsetForFocus(h, viewportH, edgeMargin, false);
                    layoutManager.scrollToPositionWithOffset(targetPos, offset);
                }
                vh.itemView.requestFocus();
                updateLongAyahIndicator();
            }
        });
    }

    private void updateLongAyahIndicator() {
        if (tvContinueHint == null || recycler == null) return;
        if (autoScrolling) {
            tvContinueHint.setVisibility(View.GONE);
            return;
        }
        View focused = getCurrentFocus();
        View itemView = focused != null ? recycler.findContainingItemView(focused) : null;
        if (itemView == null) {
            tvContinueHint.setVisibility(View.GONE);
            return;
        }
        int edgeMargin = ThemePalette.dp(this, 12);
        int tolerance = ThemePalette.dp(this, 8);
        boolean moreBelow = LongAyahScrollHelper.hasHiddenBelow(
                itemView.getBottom(), recycler.getHeight(), edgeMargin, tolerance)
                && recycler.canScrollVertically(1);
        tvContinueHint.setVisibility(moreBelow ? View.VISIBLE : View.GONE);
    }

    private void updateSurahMetaLabel() {
        if (tvSurahMeta == null || surahMeta == null) return;
        int juz = QuranRepo.getJuzFor(this, surahNumber, currentAyah);
        ReaderProfileLogic.Profile active = activeProfileId != null ? prefs.getProfile(activeProfileId) : null;
        String prefix = active != null ? ("Pembaca: " + active.name + "  ·  ") : "";
        tvSurahMeta.setText(prefix + surahMeta.meaning + "  ·  " + surahMeta.ayahCount + " Ayat  ·  "
                + surahMeta.revelation + "  ·  Juz " + juz);
    }

    private void setAutoScroll(boolean enable) {
        if (autoScrolling == enable) return;
        autoScrolling = enable;
        Choreographer.getInstance().removeFrameCallback(scrollFrameCallback);
        normalTopBar.setVisibility(enable ? View.GONE : View.VISIBLE);
        normalBottomBar.setVisibility(enable ? View.GONE : View.VISIBLE);
        autoScrollTopBar.setVisibility(enable ? View.VISIBLE : View.GONE);
        autoScrollBottomBar.setVisibility(enable ? View.VISIBLE : View.GONE);
        if (enable) {
            lastFrameNs = 0L;
            pendingScrollPx = 0f;
            if (tvContinueHint != null) tvContinueHint.setVisibility(View.GONE);
            refreshSpeedPills();
            updateAutoScrollProgress();
            Choreographer.getInstance().postFrameCallback(scrollFrameCallback);
        } else {
            RecyclerView.ViewHolder vh = recycler.findViewHolderForAdapterPosition(currentAyah);
            if (vh != null) vh.itemView.requestFocus();
            recycler.post(this::updateLongAyahIndicator);
        }
    }

    private void refreshSpeedPills() {
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());
        int spd = prefs.getAutoScrollSpeed();
        if (tvAutoScrollPillBtn != null) {
            tvAutoScrollPillBtn.setText("▶ Gulir Otomatis · " + Prefs.speedShortLabel(spd));
        }
        if (tvAutoScrollStatusPill != null) {
            tvAutoScrollStatusPill.setText("●  Gulir Otomatis Aktif · " + Prefs.speedLabel(spd));
        }
        for (int i = 0; i < 3; i++) {
            if (asSpeedPills[i] == null) continue;
            boolean active = (i == spd);
            asSpeedPills[i].setTextColor(active ? p.accentTextOn : p.muted);
            asSpeedPills[i].setBackground(ThemePalette.box(
                    active ? p.accent : p.surface,
                    active ? Color.TRANSPARENT : p.border,
                    active ? 0 : ThemePalette.dp(this, 1),
                    ThemePalette.dp(this, 12)));
        }
    }

    private void updateCurrentAyahFromViewport() {
        int first = layoutManager.findFirstVisibleItemPosition();
        int last = layoutManager.findLastVisibleItemPosition();
        if (first < 0 || last < 0) return;
        int mid = (first + last) / 2;
        int ayah = Math.max(1, Math.min(surahMeta.ayahCount, mid == 0 ? 1 : mid));
        if (ayah != currentAyah) {
            currentAyah = ayah;
            updateProgressLabel();
        }
    }

    private void updateProgressLabel() {
        if (tvProgressLeft == null) return;
        int juz = QuranRepo.getJuzFor(this, surahNumber, currentAyah);
        tvProgressLeft.setText("Juz " + juz + "  ·  Ayat " + currentAyah + " dari " + surahMeta.ayahCount);
        updateSurahMetaLabel();
    }

    private void updateAutoScrollProgress() {
        if (asProgressTrack == null || asProgressFill == null) return;
        int trackW = asProgressTrack.getWidth();
        if (trackW <= 0) return;
        int range = Math.max(1, recycler.computeVerticalScrollRange() - recycler.computeVerticalScrollExtent());
        int offset = Math.max(0, recycler.computeVerticalScrollOffset());
        float frac = Math.max(0.03f, Math.min(1f, (float) offset / range));
        ViewGroup.LayoutParams lp = asProgressFill.getLayoutParams();
        lp.width = Math.max(ThemePalette.dp(this, 16), Math.round(trackW * frac));
        asProgressFill.setLayoutParams(lp);
    }

    private void showBanner(String msg) {
        uiHandler.removeCallbacks(hideToastTask);
        tvToastBanner.setText(msg);
        tvToastBanner.setVisibility(View.VISIBLE);
        uiHandler.postDelayed(hideToastTask, 2800L);
    }

    private void openSettings() {
        setAutoScroll(false);
        SettingsDialog.show(this, prefs, () -> buildUi(currentAyah));
    }

    /** Screen 05: Menu Aksi Ayat (Saat Bapak Tekan OK pada ayat). */
    private void showVerseActionMenu(int ayahNum) {
        if (autoScrolling) setAutoScroll(false);
        int safeAyah = Math.max(1, Math.min(ayahs.size(), ayahNum));
        QuranRepo.Ayah ayah = ayahs.get(safeAyah - 1);
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());

        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        Dialog dialog = new Dialog(this);
        activeDialog = dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        FrameLayout backdrop = new FrameLayout(this);
        backdrop.setBackgroundColor(p.modalOverlay);
        backdrop.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ThemePalette.box(p.modalCard, p.borderAccent, ThemePalette.dp(this, 1), ThemePalette.dp(this, 14)));
        int pad = ThemePalette.dp(this, 20);
        card.setPadding(pad, ThemePalette.dp(this, 14), pad, ThemePalette.dp(this, 12));
        card.setLayoutParams(new FrameLayout.LayoutParams(
                ThemePalette.dp(this, 530), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        int juz = QuranRepo.getJuzFor(this, surahNumber, safeAyah);
        TextView tag = new TextView(this);
        tag.setText("QS. " + surahMeta.number + " · " + surahMeta.latin.toUpperCase()
                + "  ·  AYAT " + safeAyah + "  ·  JUZ " + juz);
        tag.setTextColor(p.gold);
        tag.setTypeface(ThemePalette.interSemi(this));
        tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        card.addView(tag);

        TextView title = new TextView(this);
        title.setText("Pilihan Ayat Ini");
        title.setTextColor(p.title);
        title.setTypeface(ThemePalette.interSemi(this));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        title.setPadding(0, ThemePalette.dp(this, 2), 0, ThemePalette.dp(this, 8));
        card.addView(title);

        // Arabic snippet pill (word-boundary truncation, flush-right RTL)
        TextView snippet = new TextView(this);
        String arPreview;
        if (ayah.arabic.length() > 95) {
            int cut = ayah.arabic.lastIndexOf(' ', 85);
            if (cut < 30) cut = 85;
            arPreview = ayah.arabic.substring(0, cut).trim() + " …";
        } else {
            arPreview = ayah.arabic + ThemePalette.endOfAyahRosette(safeAyah);
        }
        snippet.setText(arPreview);
        snippet.setTextColor(p.arabicActive);
        snippet.setTypeface(ThemePalette.lpmq(this));
        snippet.setTextSize(TypedValue.COMPLEX_UNIT_SP, 23);
        snippet.setTextDirection(View.TEXT_DIRECTION_RTL);
        snippet.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        snippet.setGravity(Gravity.RIGHT);
        snippet.setMaxLines(2);
        snippet.setBackground(ThemePalette.box(p.emeraldDeep, p.borderAccent, ThemePalette.dp(this, 1), ThemePalette.dp(this, 10)));
        snippet.setPadding(ThemePalette.dp(this, 16), ThemePalette.dp(this, 7),
                ThemePalette.dp(this, 16), ThemePalette.dp(this, 8));
        LinearLayout.LayoutParams snLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        snLp.bottomMargin = ThemePalette.dp(this, 10);
        snippet.setLayoutParams(snLp);
        card.addView(snippet);

        // 1. Simpan Terakhir Dibaca (multi-pembaca: Bapak / Ibu / lainnya)
        ReaderProfileLogic.Profile currentProf = activeProfileId != null ? prefs.getProfile(activeProfileId) : null;
        String saveSub = currentProf != null
                ? "Pilih untuk siapa (pembaca aktif: " + currentProf.name + ") · Bapak / Ibu / lainnya"
                : "Pilih untuk Bapak, Ibu, atau pembaca lain · Tersimpan permanen";
        View act1 = buildActionRow(p, "Simpan sebagai Terakhir Dibaca",
                saveSub, "Pilih", v -> {
                    dialog.dismiss();
                    activeDialog = ReaderProfileDialog.showSavePicker(
                            this, prefs, surahNumber, safeAyah, activeProfileId, saved -> {
                                activeProfileId = saved.id;
                                updateSurahMetaLabel();
                                showBanner("Tersimpan untuk " + saved.name
                                        + ": QS. " + surahMeta.latin + " · Ayat " + safeAyah);
                            });
                });
        card.addView(act1);

        // 2. Mulai Gulir Otomatis
        View act2 = buildActionRow(p, "Mulai Gulir Otomatis (" + Prefs.speedLabel(prefs.getAutoScrollSpeed()) + ")",
                "Ayat mengalir pelan ke atas · remote bisa ditaruh di meja", null, v -> {
                    dialog.dismiss();
                    setAutoScroll(true);
                });
        card.addView(act2);

        // 3. Tambah / Hapus Penanda (Bookmark)
        boolean alreadyMarked = prefs.isBookmarked(surahNumber, safeAyah);
        View act3 = buildActionRow(p,
                alreadyMarked ? "Hapus dari Daftar Penanda" : "Tambah ke Daftar Penanda (Bookmark)",
                "Simpan banyak ayat favorit (misal penanda Bapak & Ibu terpisah)", null, v -> {
                    boolean added = prefs.toggleBookmark(surahNumber, safeAyah);
                    dialog.dismiss();
                    showBanner(added
                            ? "Ditambahkan ke Penanda: QS. " + surahMeta.latin + " · Ayat " + safeAyah
                            : "Dihapus dari Penanda");
                });
        card.addView(act3);

        // 4. Loncat ke Ayat Lain
        View act4 = buildActionRow(p, "Loncat ke Ayat Lain di Surah Ini",
                "Pindah cepat ke ayat 1 – " + surahMeta.ayahCount + " tanpa menggulir jauh", null, v -> {
                    dialog.dismiss();
                    showJumpAyahDialog();
                });
        card.addView(act4);

        // 5. Pengaturan Tampilan & Kecepatan Gulir
        View act5 = buildActionRow(p, "Pengaturan Tampilan & Kecepatan Gulir",
                "Atur ukuran huruf Arab, kecepatan gulir default, tema & Latin", null, v -> {
                    dialog.dismiss();
                    openSettings();
                });
        ((LinearLayout.LayoutParams) act5.getLayoutParams()).bottomMargin = 0;
        card.addView(act5);

        TextView hint = new TextView(this);
        hint.setText("▲ ▼  Pilih Aksi     ·     OK  Jalankan     ·     Kembali  Tutup & Lanjut Baca");
        hint.setTextColor(p.muted);
        hint.setTypeface(ThemePalette.inter(this));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, ThemePalette.dp(this, 10), 0, 0);
        card.addView(hint);

        backdrop.addView(card);
        dialog.setContentView(backdrop);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        dialog.show();
        act1.post(act1::requestFocus);
    }

    private View buildActionRow(ThemePalette p, String titleText, String subText, String pillText,
                                View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        row.setClickable(true);
        row.setBackground(ThemePalette.focusableCard(this, p.surfaceSoft, p.border, p.surfaceFocus, p.accent, 10));
        row.setPadding(ThemePalette.dp(this, 12), ThemePalette.dp(this, 7),
                ThemePalette.dp(this, 14), ThemePalette.dp(this, 7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ThemePalette.dp(this, 6);
        row.setLayoutParams(lp);

        View bar = new View(this);
        bar.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(this, 2)));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ThemePalette.dp(this, 4), ThemePalette.dp(this, 32));
        barLp.rightMargin = ThemePalette.dp(this, 10);
        bar.setLayoutParams(barLp);
        bar.setVisibility(View.INVISIBLE);
        row.addView(bar);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView t = new TextView(this);
        t.setText(titleText);
        t.setTextColor(p.title);
        t.setTypeface(ThemePalette.interSemi(this));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        col.addView(t);

        TextView s = new TextView(this);
        s.setText(subText);
        s.setTextColor(p.muted);
        s.setTypeface(ThemePalette.inter(this));
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        col.addView(s);
        row.addView(col);

        if (pillText != null) {
            TextView pill = new TextView(this);
            pill.setText(pillText);
            pill.setTextColor(p.accentTextOn);
            pill.setTypeface(ThemePalette.interSemi(this));
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            pill.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(this, 12)));
            pill.setPadding(ThemePalette.dp(this, 14), ThemePalette.dp(this, 5),
                    ThemePalette.dp(this, 14), ThemePalette.dp(this, 5));
            row.addView(pill);
        }

        row.setOnFocusChangeListener((v, hasFocus) -> bar.setVisibility(hasFocus ? View.VISIBLE : View.INVISIBLE));
        row.setOnClickListener(onClick);
        return row;
    }

    /** Clean TV stepper dialog to jump to any ayah in long surahs (e.g. Al-Baqarah 1-286). */
    private void showJumpAyahDialog() {
        ThemePalette p = ThemePalette.of(prefs.isDarkMode());
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        Dialog dialog = new Dialog(this);
        activeDialog = dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final int[] picked = {currentAyah};

        FrameLayout backdrop = new FrameLayout(this);
        backdrop.setBackgroundColor(p.modalOverlay);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(ThemePalette.box(p.modalCard, p.borderAccent, ThemePalette.dp(this, 1), ThemePalette.dp(this, 14)));
        int pad = ThemePalette.dp(this, 24);
        card.setPadding(pad, pad, pad, pad);
        card.setLayoutParams(new FrameLayout.LayoutParams(
                ThemePalette.dp(this, 420), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView title = new TextView(this);
        title.setText("Loncat ke Ayat · QS. " + surahMeta.latin);
        title.setTextColor(p.title);
        title.setTypeface(ThemePalette.interSemi(this));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        card.addView(title);

        TextView tvNum = new TextView(this);
        tvNum.setText("Ayat " + picked[0] + " / " + surahMeta.ayahCount);
        tvNum.setTextColor(p.accent);
        tvNum.setTypeface(ThemePalette.interSemi(this));
        tvNum.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        tvNum.setPadding(0, ThemePalette.dp(this, 14), 0, ThemePalette.dp(this, 14));
        card.addView(tvNum);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER);
        int[] deltas = {-10, -1, 1, 10};
        String[] labels = {"-10", "-1", "+1", "+10"};
        for (int i = 0; i < deltas.length; i++) {
            final int d = deltas[i];
            TextView b = makePill(p, labels[i], p.surfaceSoft, p.title, p.border);
            if (i > 0) addLeftMargin(b, 8);
            b.setOnClickListener(v -> {
                picked[0] = Math.max(1, Math.min(surahMeta.ayahCount, picked[0] + d));
                tvNum.setText("Ayat " + picked[0] + " / " + surahMeta.ayahCount);
            });
            btnRow.addView(b);
        }
        card.addView(btnRow);

        TextView btnGo = makePill(p, "Buka Ayat Ini →", p.accent, p.accentTextOn, Color.TRANSPARENT);
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(
                ThemePalette.dp(this, 220), ViewGroup.LayoutParams.WRAP_CONTENT);
        goLp.topMargin = ThemePalette.dp(this, 16);
        btnGo.setLayoutParams(goLp);
        btnGo.setOnClickListener(v -> {
            dialog.dismiss();
            currentAyah = picked[0];
            layoutManager.scrollToPositionWithOffset(currentAyah, ThemePalette.dp(this, 16));
            updateProgressLabel();
            recycler.post(() -> {
                RecyclerView.ViewHolder vh = recycler.findViewHolderForAdapterPosition(currentAyah);
                if (vh != null) vh.itemView.requestFocus();
            });
        });
        card.addView(btnGo);

        backdrop.addView(card);
        dialog.setContentView(backdrop);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        dialog.show();
        btnGo.post(btnGo::requestFocus);
    }

    private TextView makePill(ThemePalette p, String text, int fill, int textColor, int stroke) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTypeface(ThemePalette.interSemi(this));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setBackground(ThemePalette.focusablePill(this, fill, stroke, p.surfaceFocus, p.accent));
        tv.setPadding(ThemePalette.dp(this, 12), ThemePalette.dp(this, 6),
                ThemePalette.dp(this, 12), ThemePalette.dp(this, 6));
        return tv;
    }

    private void addLeftMargin(View v, int dpVal) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = ThemePalette.dp(this, dpVal);
        v.setLayoutParams(lp);
    }

    // === VERSE RECYCLER ADAPTER ===
    private final class VerseAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int TYPE_HEADER = 0;
        private static final int TYPE_VERSE = 1;
        private static final int TYPE_FOOTER = 2;

        private final ThemePalette p;

        VerseAdapter(ThemePalette p) {
            this.p = p;
        }

        @Override
        public int getItemViewType(int pos) {
            if (pos == 0) return TYPE_HEADER;
            if (pos <= ayahs.size()) return TYPE_VERSE;
            return TYPE_FOOTER;
        }

        @Override
        public int getItemCount() {
            return ayahs.size() + 1 + (surahNumber < 114 ? 1 : 0);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_HEADER) {
                LinearLayout box = new LinearLayout(parent.getContext());
                box.setOrientation(LinearLayout.VERTICAL);
                box.setGravity(Gravity.CENTER);
                box.setBackground(ThemePalette.box(p.emeraldDeep, p.borderAccent, ThemePalette.dp(parent.getContext(), 1), ThemePalette.dp(parent.getContext(), 10)));
                box.setPadding(ThemePalette.dp(parent.getContext(), 20), ThemePalette.dp(parent.getContext(), 10),
                        ThemePalette.dp(parent.getContext(), 20), ThemePalette.dp(parent.getContext(), 12));
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = ThemePalette.dp(parent.getContext(), 10);
                box.setLayoutParams(lp);

                TextView surahAr = new TextView(parent.getContext());
                surahAr.setText("سورة " + surahMeta.arabic);
                surahAr.setTextColor(p.gold);
                surahAr.setTypeface(ThemePalette.arefBold(parent.getContext()));
                surahAr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 27);
                surahAr.setGravity(Gravity.CENTER);
                box.addView(surahAr);

                // Show Basmalah header for all surahs except Al-Fatihah (1: Basmalah is Ayat 1) & At-Taubah (9)
                if (surahNumber != 1 && surahNumber != 9) {
                    TextView basmalah = new TextView(parent.getContext());
                    basmalah.setText("بِسْمِ اللّٰهِ الرَّحْمٰنِ الرَّحِيْمِ");
                    basmalah.setTextColor(p.arabicActive);
                    basmalah.setTypeface(ThemePalette.lpmq(parent.getContext()));
                    basmalah.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
                    basmalah.setGravity(Gravity.CENTER);
                    basmalah.setPadding(0, ThemePalette.dp(parent.getContext(), 4), 0, 0);
                    box.addView(basmalah);
                }
                return new RecyclerView.ViewHolder(box) {};
            }

            if (viewType == TYPE_FOOTER) {
                LinearLayout box = new LinearLayout(parent.getContext());
                box.setOrientation(LinearLayout.HORIZONTAL);
                box.setGravity(Gravity.CENTER);
                box.setFocusable(true);
                box.setFocusableInTouchMode(true);
                box.setClickable(true);
                box.setBackground(ThemePalette.focusableCard(parent.getContext(), p.emeraldDeep, p.borderAccent, p.surfaceFocus, p.accent, 12));
                box.setPadding(ThemePalette.dp(parent.getContext(), 20), ThemePalette.dp(parent.getContext(), 18),
                        ThemePalette.dp(parent.getContext(), 20), ThemePalette.dp(parent.getContext(), 18));
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = ThemePalette.dp(parent.getContext(), 8);
                lp.bottomMargin = ThemePalette.dp(parent.getContext(), 20);
                box.setLayoutParams(lp);

                QuranRepo.SurahMeta next = QuranRepo.getSurah(parent.getContext(), surahNumber + 1);
                TextView tv = new TextView(parent.getContext());
                tv.setText("Lanjut ke Surah Berikutnya: QS. " + next.number + " · " + next.latin + "  →");
                tv.setTextColor(p.accent);
                tv.setTypeface(ThemePalette.interSemi(parent.getContext()));
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                box.addView(tv);
                box.setOnClickListener(v -> {
                    surahNumber++;
                    loadSurahAndBuildUi(1);
                });
                return new RecyclerView.ViewHolder(box) {};
            }

            // VERSE ROW
            LinearLayout card = new LinearLayout(parent.getContext());
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
            card.setClickable(true);
            card.setBackground(ThemePalette.focusableCard(parent.getContext(), p.surface, p.border, p.surfaceFocus, p.accent, 11));
            card.setPadding(ThemePalette.dp(parent.getContext(), 10), ThemePalette.dp(parent.getContext(), 14),
                    ThemePalette.dp(parent.getContext(), 22), ThemePalette.dp(parent.getContext(), 16));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = ThemePalette.dp(parent.getContext(), 9);
            card.setLayoutParams(lp);

            // Left vertical accent bar (appears when focused)
            View bar = new View(parent.getContext());
            bar.setBackground(ThemePalette.box(p.accent, Color.TRANSPARENT, 0, ThemePalette.dp(parent.getContext(), 2)));
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                    ThemePalette.dp(parent.getContext(), 4), ViewGroup.LayoutParams.MATCH_PARENT);
            barLp.rightMargin = ThemePalette.dp(parent.getContext(), 10);
            bar.setLayoutParams(barLp);
            bar.setVisibility(View.INVISIBLE);
            card.addView(bar);

            // Left badge column
            LinearLayout badgeCol = new LinearLayout(parent.getContext());
            badgeCol.setOrientation(LinearLayout.VERTICAL);
            badgeCol.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams bcLp = new LinearLayout.LayoutParams(
                    ThemePalette.dp(parent.getContext(), 44), ViewGroup.LayoutParams.WRAP_CONTENT);
            bcLp.rightMargin = ThemePalette.dp(parent.getContext(), 14);
            bcLp.topMargin = ThemePalette.dp(parent.getContext(), 4);
            badgeCol.setLayoutParams(bcLp);

            TextView numBadge = new TextView(parent.getContext());
            numBadge.setTypeface(ThemePalette.interSemi(parent.getContext()));
            numBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            numBadge.setGravity(Gravity.CENTER);
            numBadge.setLayoutParams(new LinearLayout.LayoutParams(
                    ThemePalette.dp(parent.getContext(), 36), ThemePalette.dp(parent.getContext(), 28)));
            badgeCol.addView(numBadge);
            card.addView(badgeCol);

            // Right reading content column
            LinearLayout content = new LinearLayout(parent.getContext());
            content.setOrientation(LinearLayout.VERTICAL);
            content.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvArabic = new TextView(parent.getContext());
            tvArabic.setTypeface(ThemePalette.lpmq(parent.getContext()));
            tvArabic.setTextDirection(View.TEXT_DIRECTION_RTL);
            tvArabic.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            tvArabic.setGravity(Gravity.RIGHT);
            tvArabic.setLineSpacing(ThemePalette.dp(parent.getContext(), 6), 1.35f);
            tvArabic.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            content.addView(tvArabic);

            TextView tvLatin = new TextView(parent.getContext());
            tvLatin.setTypeface(ThemePalette.inter(parent.getContext()));
            tvLatin.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            tvLatin.setLineSpacing(ThemePalette.dp(parent.getContext(), 2), 1.25f);
            tvLatin.setPadding(0, ThemePalette.dp(parent.getContext(), 10), 0, 0);
            content.addView(tvLatin);

            TextView tvTrans = new TextView(parent.getContext());
            tvTrans.setTypeface(ThemePalette.inter(parent.getContext()));
            tvTrans.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            tvTrans.setLineSpacing(ThemePalette.dp(parent.getContext(), 3), 1.3f);
            tvTrans.setPadding(0, ThemePalette.dp(parent.getContext(), 6), 0, 0);
            content.addView(tvTrans);

            card.addView(content);
            return new VerseVH(card, bar, numBadge, tvArabic, tvLatin, tvTrans);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int pos) {
            if (!(holder instanceof VerseVH)) return;
            VerseVH h = (VerseVH) holder;
            QuranRepo.Ayah a = ayahs.get(pos - 1);

            h.numBadge.setText(String.valueOf(a.number));
            h.tvArabic.setText(a.arabic + ThemePalette.endOfAyahRosette(a.number));
            h.tvArabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.getArabicSizeSp());

            if (prefs.isShowLatin() && !a.latin.isEmpty()) {
                h.tvLatin.setVisibility(View.VISIBLE);
                h.tvLatin.setText(a.latin);
            } else {
                h.tvLatin.setVisibility(View.GONE);
            }

            if (prefs.isShowTranslation()) {
                h.tvTrans.setVisibility(View.VISIBLE);
                h.tvTrans.setText(a.indonesian);
            } else {
                h.tvTrans.setVisibility(View.GONE);
            }

            applyVerseStyle(h, h.card.hasFocus());

            h.card.setOnFocusChangeListener((v, hasFocus) -> {
                applyVerseStyle(h, hasFocus);
                if (hasFocus) {
                    currentAyah = a.number;
                    updateProgressLabel();
                    recycler.post(ReaderActivity.this::updateLongAyahIndicator);
                }
            });

            h.card.setOnClickListener(v -> {
                currentAyah = a.number;
                showVerseActionMenu(a.number);
            });
        }

        private void applyVerseStyle(VerseVH h, boolean focused) {
            h.bar.setVisibility(focused ? View.VISIBLE : View.INVISIBLE);
            h.numBadge.setTextColor(focused ? p.accentTextOn : p.gold);
            h.numBadge.setBackground(ThemePalette.box(
                    focused ? p.accent : p.badgeBg,
                    focused ? Color.TRANSPARENT : p.badgeBorder,
                    focused ? 0 : ThemePalette.dp(ReaderActivity.this, 1),
                    ThemePalette.dp(ReaderActivity.this, 8)));
            h.tvArabic.setTextColor(focused ? p.arabicActive : p.arabic);
            h.tvLatin.setTextColor(focused ? p.latinActive : p.latin);
            h.tvTrans.setTextColor(focused ? p.bodyActive : p.body);
        }

        final class VerseVH extends RecyclerView.ViewHolder {
            final LinearLayout card;
            final View bar;
            final TextView numBadge, tvArabic, tvLatin, tvTrans;

            VerseVH(LinearLayout card, View bar, TextView numBadge, TextView tvArabic,
                    TextView tvLatin, TextView tvTrans) {
                super(card);
                this.card = card;
                this.bar = bar;
                this.numBadge = numBadge;
                this.tvArabic = tvArabic;
                this.tvLatin = tvLatin;
                this.tvTrans = tvTrans;
            }
        }
    }
}
