package com.keluarga.qurantv;

import android.icu.util.IslamicCalendar;

import java.util.Calendar;
import java.util.Locale;

/**
 * 100% offline Kemenag RI astronomical prayer-time calculator.
 * Criteria: Fajr 20 deg, Isha 18 deg, Asr Shafi'i (shadow factor 1), Ihtiyat +2 min, Imsak = Subuh - 10 min.
 */
public final class PrayerTimes {
    public static final class DaySchedule {
        public final int imsakMin;
        public final int subuhMin;
        public final int terbitMin;
        public final int dzuhurMin;
        public final int asharMin;
        public final int maghribMin;
        public final int isyaMin;
        public final String tzLabel;

        public DaySchedule(int imsakMin, int subuhMin, int terbitMin, int dzuhurMin,
                           int asharMin, int maghribMin, int isyaMin, String tzLabel) {
            this.imsakMin = imsakMin;
            this.subuhMin = subuhMin;
            this.terbitMin = terbitMin;
            this.dzuhurMin = dzuhurMin;
            this.asharMin = asharMin;
            this.maghribMin = maghribMin;
            this.isyaMin = isyaMin;
            this.tzLabel = tzLabel;
        }

        public int[] mainFiveMinutes() {
            return new int[]{subuhMin, dzuhurMin, asharMin, maghribMin, isyaMin};
        }

        public int[] allSixMinutes() {
            return new int[]{subuhMin, terbitMin, dzuhurMin, asharMin, maghribMin, isyaMin};
        }
    }

    public static final class NextPrayer {
        public final int indexInSix; // 0=Subuh, 2=Dzuhur, 3=Ashar, 4=Maghrib, 5=Isya
        public final String name;
        public final int timeMinutes;
        public final int minutesRemaining;

        public NextPrayer(int indexInSix, String name, int timeMinutes, int minutesRemaining) {
            this.indexInSix = indexInSix;
            this.name = name;
            this.timeMinutes = timeMinutes;
            this.minutesRemaining = minutesRemaining;
        }
    }

    public static DaySchedule calculate(int year, int month1to12, int day,
                                        double lat, double lon, int tzOffset, String tzLabel) {
        double jd = julianDate(year, month1to12, day) - lon / (15.0 * 24.0);
        double d = jd - 2451545.0;

        // Solar position (USNO / PrayTimes standard)
        double g = fixAngle(357.529 + 0.98560028 * d);
        double q = fixAngle(280.459 + 0.98564736 * d);
        double l = fixAngle(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g));
        double e = 23.439 - 0.00000036 * d;
        double ra = darctan2(dcos(e) * dsin(l), dcos(l)) / 15.0;
        ra = fixHour(ra);
        double decl = darcsin(dsin(e) * dsin(l));
        double eqTime = q / 15.0 - ra;
        if (eqTime > 12.0) eqTime -= 24.0;
        if (eqTime < -12.0) eqTime += 24.0;

        double transit = 12.0 + tzOffset - lon / 15.0 - eqTime;

        double sunriseAngle = 0.8333; // standard atmospheric refraction + solar semi-diameter
        double fajrH = transit - hourAngle(20.0, lat, decl);
        double sunriseH = transit - hourAngle(sunriseAngle, lat, decl);
        double maghribH = transit + hourAngle(sunriseAngle, lat, decl);
        double ishaH = transit + hourAngle(18.0, lat, decl);

        // Shafi'i Asr: shadow length = 1 + tan(|lat - decl|)
        double asrAlt = darccot(1.0 + dtan(Math.abs(lat - decl)));
        double asrH = transit + hourAngle(-asrAlt, lat, decl);

        // Kemenag RI Ihtiyat (+2 min safety margin; Terbit -2 min; Imsak = Subuh - 10 min)
        int subuh = toMinutes(fajrH) + 2;
        int imsak = subuh - 10;
        int terbit = toMinutes(sunriseH) - 2;
        int dzuhur = toMinutes(transit) + 2;
        int ashar = toMinutes(asrH) + 2;
        int maghrib = toMinutes(maghribH) + 2;
        int isya = toMinutes(ishaH) + 2;

        return new DaySchedule(imsak, subuh, terbit, dzuhur, ashar, maghrib, isya, tzLabel);
    }

    public static DaySchedule calculateToday(IndonesianCities.City city) {
        Calendar cal = Calendar.getInstance();
        return calculate(
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH),
                city.lat, city.lon, city.tzOffset, city.tzLabel
        );
    }

    public static NextPrayer getNextPrayer(DaySchedule sched, int nowMinutes) {
        int[] indices = {0, 2, 3, 4, 5};
        String[] names = {"Subuh", "Dzuhur", "Ashar", "Maghrib", "Isya"};
        int[] times = sched.mainFiveMinutes();
        for (int i = 0; i < times.length; i++) {
            if (times[i] > nowMinutes) {
                return new NextPrayer(indices[i], names[i], times[i], times[i] - nowMinutes);
            }
        }
        int rem = (24 * 60 - nowMinutes) + sched.subuhMin;
        return new NextPrayer(0, "Subuh", sched.subuhMin, rem);
    }

    public static String formatHm(int totalMinutes) {
        int m = ((totalMinutes % 1440) + 1440) % 1440;
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    public static String formatRemaining(int minutes) {
        if (minutes <= 0) return "Sekarang";
        int h = minutes / 60;
        int m = minutes % 60;
        if (h == 0) return m + " menit lagi";
        if (m == 0) return h + " jam lagi";
        return h + " jam " + m + " menit lagi";
    }

    private static final String[] DAYS_ID = {"Minggu", "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu"};
    private static final String[] MONTHS_ID = {
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };
    private static final String[] HIJRI_MONTHS_ID = {
            "Muharram", "Safar", "Rabiul Awal", "Rabiul Akhir",
            "Jumadil Awal", "Jumadil Akhir", "Rajab", "Sya'ban",
            "Ramadhan", "Syawal", "Zulqaidah", "Zulhijjah"
    };

    public static String formatGregorianId(Calendar cal) {
        String dayName = DAYS_ID[cal.get(Calendar.DAY_OF_WEEK) - 1];
        int day = cal.get(Calendar.DAY_OF_MONTH);
        String month = MONTHS_ID[cal.get(Calendar.MONTH)];
        int year = cal.get(Calendar.YEAR);
        return dayName + ", " + day + " " + month + " " + year;
    }

    public static String formatHijriId(Calendar cal) {
        try {
            IslamicCalendar hc = new IslamicCalendar();
            hc.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
            hc.setTimeInMillis(cal.getTimeInMillis());
            int d = hc.get(IslamicCalendar.DAY_OF_MONTH);
            int m = hc.get(IslamicCalendar.MONTH);
            int y = hc.get(IslamicCalendar.YEAR);
            String mName = (m >= 0 && m < HIJRI_MONTHS_ID.length) ? HIJRI_MONTHS_ID[m] : "";
            return d + " " + mName + " " + y + " H";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static int toMinutes(double hours) {
        double h = fixHour(hours);
        return (int) Math.round(h * 60.0);
    }

    private static double hourAngle(double depressionDeg, double lat, double decl) {
        double num = -dsin(depressionDeg) - dsin(lat) * dsin(decl);
        double den = dcos(lat) * dcos(decl);
        double ratio = Math.max(-1.0, Math.min(1.0, num / den));
        return darccos(ratio) / 15.0;
    }

    private static double julianDate(int y, int m, int d) {
        if (m <= 2) {
            y -= 1;
            m += 12;
        }
        int a = y / 100;
        int b = 2 - a + (a / 4);
        return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + b - 1524.5;
    }

    private static double dsin(double deg) { return Math.sin(Math.toRadians(deg)); }
    private static double dcos(double deg) { return Math.cos(Math.toRadians(deg)); }
    private static double dtan(double deg) { return Math.tan(Math.toRadians(deg)); }
    private static double darcsin(double x) { return Math.toDegrees(Math.asin(x)); }
    private static double darccos(double x) { return Math.toDegrees(Math.acos(x)); }
    private static double darctan2(double y, double x) { return Math.toDegrees(Math.atan2(y, x)); }
    private static double darccot(double x) { return Math.toDegrees(Math.atan(1.0 / x)); }
    private static double fixAngle(double a) { double r = a % 360.0; return r < 0 ? r + 360.0 : r; }
    private static double fixHour(double h) { double r = h % 24.0; return r < 0 ? r + 24.0 : r; }
}
