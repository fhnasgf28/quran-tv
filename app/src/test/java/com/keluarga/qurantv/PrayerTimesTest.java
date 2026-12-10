package com.keluarga.qurantv;

import org.junit.Test;
import static org.junit.Assert.*;

public class PrayerTimesTest {
    @Test
    public void jakartaDecemberMatchesKemenagRange() {
        // Jakarta: -6.2088, 106.8456, WIB (+7), Dec 9, 2026
        PrayerTimes.DaySchedule s = PrayerTimes.calculate(2026, 12, 9, -6.2088, 106.8456, 7, "WIB");
        // Verify sensible Kemenag RI December windows for Jakarta
        assertTrue("Subuh should be 04:00..04:30, got " + PrayerTimes.formatHm(s.subuhMin),
                s.subuhMin >= 240 && s.subuhMin <= 270);
        assertTrue("Terbit should be 05:20..05:50, got " + PrayerTimes.formatHm(s.terbitMin),
                s.terbitMin >= 320 && s.terbitMin <= 350);
        assertTrue("Dzuhur should be 11:35..12:05, got " + PrayerTimes.formatHm(s.dzuhurMin),
                s.dzuhurMin >= 695 && s.dzuhurMin <= 725);
        assertTrue("Ashar should be 15:00..15:35, got " + PrayerTimes.formatHm(s.asharMin),
                s.asharMin >= 900 && s.asharMin <= 935);
        assertTrue("Maghrib should be 17:50..18:20, got " + PrayerTimes.formatHm(s.maghribMin),
                s.maghribMin >= 1070 && s.maghribMin <= 1100);
        assertTrue("Isya should be 19:00..19:35, got " + PrayerTimes.formatHm(s.isyaMin),
                s.isyaMin >= 1140 && s.isyaMin <= 1175);
        assertEquals(s.subuhMin - 10, s.imsakMin);
    }

    @Test
    public void nextPrayerWrapsAfterIsya() {
        PrayerTimes.DaySchedule s = PrayerTimes.calculate(2026, 12, 9, -6.2088, 106.8456, 7, "WIB");
        PrayerTimes.NextPrayer np = PrayerTimes.getNextPrayer(s, 23 * 60);
        assertEquals("Subuh", np.name);
        assertEquals(0, np.indexInSix);
        assertTrue(np.minutesRemaining > 240 && np.minutesRemaining < 360);
    }
}
