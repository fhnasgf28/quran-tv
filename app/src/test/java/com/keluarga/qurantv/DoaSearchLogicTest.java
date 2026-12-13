package com.keluarga.qurantv;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DoaSearchLogicTest {

    private List<DoaSearchLogic.DoaItem> loadRealAssetDataset() throws Exception {
        File assetFile = new File("src/main/assets/doa/doa.json");
        if (!assetFile.exists()) {
            assetFile = new File("app/src/main/assets/doa/doa.json");
        }
        assertTrue("Expected offline doa.json asset at " + assetFile.getAbsolutePath(), assetFile.exists());
        String raw = new String(Files.readAllBytes(assetFile.toPath()), StandardCharsets.UTF_8);
        return DoaRepo.parseJson(raw);
    }

    @Test
    public void phoneticNormalizerHandlesIndonesianIslamicSpellingVariants() {
        assertEquals(DoaSearchLogic.normalizePhonetic("Tahajjud"), DoaSearchLogic.normalizePhonetic("tahajud"));
        assertEquals(DoaSearchLogic.normalizePhonetic("Dhuha"), DoaSearchLogic.normalizePhonetic("duha"));
        assertEquals(DoaSearchLogic.normalizePhonetic("Istikharah"), DoaSearchLogic.normalizePhonetic("istikoroh"));
        assertEquals(DoaSearchLogic.normalizePhonetic("Qunut"), DoaSearchLogic.normalizePhonetic("kunut"));
        assertEquals(DoaSearchLogic.normalizePhonetic("Shalat"), DoaSearchLogic.normalizePhonetic("sholat"));
        assertEquals(DoaSearchLogic.normalizePhonetic("Dzikir"), DoaSearchLogic.normalizePhonetic("zikir"));
        assertEquals(DoaSearchLogic.normalizePhonetic("Taubat"), DoaSearchLogic.normalizePhonetic("tobat"));
        assertEquals(DoaSearchLogic.normalizePhonetic("Sholawat"), DoaSearchLogic.normalizePhonetic("shalawat"));
    }

    @Test
    public void voiceQueryCleanerStripsConversationalPrefixes() {
        assertEquals("tahajud", DoaSearchLogic.cleanVoiceQuery("Tolong cari doa tahajud"));
        assertEquals("istikharah", DoaSearchLogic.cleanVoiceQuery("Buka doa istikharah"));
        assertEquals("dhuha", DoaSearchLogic.cleanVoiceQuery("Carikan doa untuk dhuha"));
        assertEquals("orang tua", DoaSearchLogic.cleanVoiceQuery("doa untuk orang tua"));
    }

    @Test
    public void realOfflineDatasetLoads300PlusPrayersAndFindsKeySunnahPrayers() throws Exception {
        List<DoaSearchLogic.DoaItem> all = loadRealAssetDataset();
        assertTrue("Expected >= 300 offline prayers, got " + all.size(), all.size() >= 300);

        for (DoaSearchLogic.DoaItem it : all) {
            assertFalse("Empty title for " + it.id, it.title.isEmpty());
            assertFalse("Empty arabic for " + it.id, it.arabic.isEmpty());
            assertFalse("Empty category for " + it.id, it.category.isEmpty());
        }

        Set<String> favs = new HashSet<>(Arrays.asList("sunnah_tahajjud", "sunnah_dhuha"));

        List<DoaSearchLogic.DoaItem> tahajud = DoaSearchLogic.search(all, DoaSearchLogic.CAT_ALL, favs, "tahajud");
        assertFalse(tahajud.isEmpty());
        assertEquals("sunnah_tahajjud", tahajud.get(0).id);

        List<DoaSearchLogic.DoaItem> duha = DoaSearchLogic.search(all, DoaSearchLogic.CAT_ALL, favs, "duha");
        assertFalse(duha.isEmpty());
        assertEquals("sunnah_dhuha", duha.get(0).id);

        List<DoaSearchLogic.DoaItem> istik = DoaSearchLogic.search(all, DoaSearchLogic.CAT_ALL, favs, "istikoroh");
        assertFalse(istik.isEmpty());
        assertEquals("sunnah_istikharah", istik.get(0).id);

        List<DoaSearchLogic.DoaItem> hajat = DoaSearchLogic.search(all, DoaSearchLogic.CAT_ALL, favs, "sholat hajat");
        assertFalse(hajat.isEmpty());
        assertEquals("sunnah_hajat", hajat.get(0).id);

        List<DoaSearchLogic.DoaItem> kunut = DoaSearchLogic.search(all, DoaSearchLogic.CAT_ALL, favs, "kunut");
        assertFalse(kunut.isEmpty());
        assertTrue(kunut.get(0).title.toLowerCase().contains("qunut"));

        List<DoaSearchLogic.DoaItem> tahlil = DoaSearchLogic.search(all, DoaSearchLogic.CAT_ALL, favs, "tahlil");
        assertFalse(tahlil.isEmpty());

        List<DoaSearchLogic.DoaItem> ortu = DoaSearchLogic.search(all, DoaSearchLogic.CAT_ALL, favs, "ortu");
        assertFalse(ortu.isEmpty());
        assertTrue(ortu.get(0).title.toLowerCase().contains("orang tua"));

        List<DoaSearchLogic.DoaItem> favOnly = DoaSearchLogic.search(all, DoaSearchLogic.CAT_FAVORITES, favs, "");
        assertEquals(2, favOnly.size());
    }

    @Test
    public void categoryFilterWorksWithEmptyQueryAndExpandsAcrossAllWhenSearching() throws Exception {
        List<DoaSearchLogic.DoaItem> all = loadRealAssetDataset();
        List<DoaSearchLogic.DoaItem> sunnahOnly = DoaSearchLogic.search(
                all, "Shalat Sunnah", Collections.emptySet(), "");
        assertTrue(sunnahOnly.size() >= 10);
        for (DoaSearchLogic.DoaItem it : sunnahOnly) {
            assertEquals("Shalat Sunnah", it.category);
        }

        // Searching "tahlil" while Shalat Sunnah tab was active must still find Tahlil globally
        List<DoaSearchLogic.DoaItem> cross = DoaSearchLogic.search(
                all, "Shalat Sunnah", Collections.emptySet(), "tahlil");
        assertFalse(cross.isEmpty());
    }
}
