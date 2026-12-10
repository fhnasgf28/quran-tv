package com.keluarga.qurantv;

/**
 * Built-in offline catalog of major Indonesian cities & regencies across WIB (+7), WITA (+8), WIT (+9).
 */
public final class IndonesianCities {
    public static final class City {
        public final String name;
        public final String region;
        public final double lat;
        public final double lon;
        public final int tzOffset;
        public final String tzLabel;

        public City(String name, String region, double lat, double lon, int tzOffset, String tzLabel) {
            this.name = name;
            this.region = region;
            this.lat = lat;
            this.lon = lon;
            this.tzOffset = tzOffset;
            this.tzLabel = tzLabel;
        }

        public String displayName() {
            return name + " (" + tzLabel + ")";
        }
    }

    public static final City[] ALL = new City[]{
            // Jabodetabek & Jawa Barat
            new City("Jakarta", "DKI Jakarta", -6.2088, 106.8456, 7, "WIB"),
            new City("Bogor", "Jawa Barat", -6.5971, 106.8060, 7, "WIB"),
            new City("Depok", "Jawa Barat", -6.4025, 106.7942, 7, "WIB"),
            new City("Tangerang", "Banten", -6.1783, 106.6319, 7, "WIB"),
            new City("Bekasi", "Jawa Barat", -6.2383, 106.9756, 7, "WIB"),
            new City("Serang", "Banten", -6.1200, 106.1503, 7, "WIB"),
            new City("Bandung", "Jawa Barat", -6.9175, 107.6191, 7, "WIB"),
            new City("Cirebon", "Jawa Barat", -6.7320, 108.5523, 7, "WIB"),
            new City("Tasikmalaya", "Jawa Barat", -7.3274, 108.2207, 7, "WIB"),
            new City("Sukabumi", "Jawa Barat", -6.9277, 106.9300, 7, "WIB"),
            new City("Karawang", "Jawa Barat", -6.3227, 107.3376, 7, "WIB"),
            // Jawa Tengah & DIY
            new City("Semarang", "Jawa Tengah", -6.9667, 110.4167, 7, "WIB"),
            new City("Yogyakarta", "DI Yogyakarta", -7.7956, 110.3695, 7, "WIB"),
            new City("Surakarta (Solo)", "Jawa Tengah", -7.5755, 110.8243, 7, "WIB"),
            new City("Purwokerto", "Jawa Tengah", -7.4314, 109.2478, 7, "WIB"),
            new City("Tegal", "Jawa Tengah", -6.8694, 109.1402, 7, "WIB"),
            new City("Pekalongan", "Jawa Tengah", -6.8898, 109.6746, 7, "WIB"),
            new City("Magelang", "Jawa Tengah", -7.4797, 110.2177, 7, "WIB"),
            new City("Kudus", "Jawa Tengah", -6.8048, 110.8405, 7, "WIB"),
            // Jawa Timur
            new City("Surabaya", "Jawa Timur", -7.2575, 112.7521, 7, "WIB"),
            new City("Malang", "Jawa Timur", -7.9666, 112.6326, 7, "WIB"),
            new City("Sidoarjo", "Jawa Timur", -7.4478, 112.7183, 7, "WIB"),
            new City("Gresik", "Jawa Timur", -7.1567, 112.6555, 7, "WIB"),
            new City("Kediri", "Jawa Timur", -7.8480, 112.0178, 7, "WIB"),
            new City("Jember", "Jawa Timur", -8.1845, 113.6681, 7, "WIB"),
            new City("Banyuwangi", "Jawa Timur", -8.2192, 114.3691, 7, "WIB"),
            new City("Madiun", "Jawa Timur", -7.6298, 111.5239, 7, "WIB"),
            new City("Pasuruan", "Jawa Timur", -7.6453, 112.9075, 7, "WIB"),
            // Sumatra
            new City("Banda Aceh", "Aceh", 5.5483, 95.3238, 7, "WIB"),
            new City("Medan", "Sumatera Utara", 3.5952, 98.6722, 7, "WIB"),
            new City("Padang", "Sumatera Barat", -0.9471, 100.4172, 7, "WIB"),
            new City("Pekanbaru", "Riau", 0.5071, 101.4478, 7, "WIB"),
            new City("Batam", "Kepulauan Riau", 1.0456, 104.0305, 7, "WIB"),
            new City("Jambi", "Jambi", -1.6101, 103.6131, 7, "WIB"),
            new City("Palembang", "Sumatera Selatan", -2.9761, 104.7754, 7, "WIB"),
            new City("Bengkulu", "Bengkulu", -3.8004, 102.2655, 7, "WIB"),
            new City("Bandar Lampung", "Lampung", -5.4292, 105.2610, 7, "WIB"),
            new City("Pangkal Pinang", "Bangka Belitung", -2.1316, 106.1169, 7, "WIB"),
            // Kalimantan
            new City("Pontianak", "Kalimantan Barat", -0.0263, 109.3425, 7, "WIB"),
            new City("Palangka Raya", "Kalimantan Tengah", -2.2136, 113.9108, 7, "WIB"),
            new City("Banjarmasin", "Kalimantan Selatan", -3.3194, 114.5908, 8, "WITA"),
            new City("Balikpapan", "Kalimantan Timur", -1.2379, 116.8529, 8, "WITA"),
            new City("Samarinda", "Kalimantan Timur", -0.5022, 117.1536, 8, "WITA"),
            new City("Tarakan", "Kalimantan Utara", 3.3274, 117.5785, 8, "WITA"),
            // Bali & Nusa Tenggara
            new City("Denpasar", "Bali", -8.6705, 115.2126, 8, "WITA"),
            new City("Mataram", "Nusa Tenggara Barat", -8.5833, 116.1167, 8, "WITA"),
            new City("Kupang", "Nusa Tenggara Timur", -10.1772, 123.6070, 8, "WITA"),
            // Sulawesi
            new City("Makassar", "Sulawesi Selatan", -5.1477, 119.4327, 8, "WITA"),
            new City("Manado", "Sulawesi Utara", 1.4748, 124.8421, 8, "WITA"),
            new City("Palu", "Sulawesi Tengah", -0.8917, 119.8707, 8, "WITA"),
            new City("Kendari", "Sulawesi Tenggara", -3.9985, 122.5129, 8, "WITA"),
            new City("Gorontalo", "Gorontalo", 0.5435, 123.0568, 8, "WITA"),
            new City("Mamuju", "Sulawesi Barat", -2.6748, 118.8885, 8, "WITA"),
            // Maluku & Papua
            new City("Ambon", "Maluku", -3.6954, 128.1814, 9, "WIT"),
            new City("Ternate", "Maluku Utara", 0.7893, 127.3878, 9, "WIT"),
            new City("Sorong", "Papua Barat Daya", -0.8762, 131.2558, 9, "WIT"),
            new City("Manokwari", "Papua Barat", -0.8615, 134.0620, 9, "WIT"),
            new City("Jayapura", "Papua", -2.5916, 140.6690, 9, "WIT"),
            new City("Merauke", "Papua Selatan", -8.4932, 140.4018, 9, "WIT")
    };
}
