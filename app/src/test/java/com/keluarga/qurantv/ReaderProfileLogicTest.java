package com.keluarga.qurantv;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class ReaderProfileLogicTest {
    @Test
    public void defaultSeedCreatesBapakAndIbuAndMigratesLegacyPositionToBapak() {
        List<ReaderProfileLogic.Profile> migrated =
                ReaderProfileLogic.seedInitial(true, 2, 142, 1000L);
        assertEquals(2, migrated.size());
        assertEquals("bapak", migrated.get(0).id);
        assertEquals("Bapak", migrated.get(0).name);
        assertTrue(migrated.get(0).hasPosition);
        assertEquals(2, migrated.get(0).surah);
        assertEquals(142, migrated.get(0).ayah);
        assertFalse(migrated.get(0).removable);

        assertEquals("ibu", migrated.get(1).id);
        assertEquals("Ibu", migrated.get(1).name);
        assertFalse(migrated.get(1).hasPosition);
        assertEquals(1, migrated.get(1).surah);
        assertEquals(1, migrated.get(1).ayah);
        assertFalse(migrated.get(1).removable);
    }

    @Test
    public void savePositionUpdatesOnlyTargetProfileWithoutOverwritingOthers() {
        List<ReaderProfileLogic.Profile> list =
                ReaderProfileLogic.seedInitial(false, 1, 1, 1000L);

        list = ReaderProfileLogic.savePosition(list, "bapak", 2, 282, 2000L);
        list = ReaderProfileLogic.savePosition(list, "ibu", 36, 12, 3000L);

        ReaderProfileLogic.Profile bapak = ReaderProfileLogic.findById(list, "bapak");
        ReaderProfileLogic.Profile ibu = ReaderProfileLogic.findById(list, "ibu");
        assertNotNull(bapak);
        assertNotNull(ibu);

        assertEquals(2, bapak.surah);
        assertEquals(282, bapak.ayah);
        assertEquals(2000L, bapak.updatedAtMs);

        assertEquals(36, ibu.surah);
        assertEquals(12, ibu.ayah);
        assertEquals(3000L, ibu.updatedAtMs);

        // Most recently saved profile is Ibu
        ReaderProfileLogic.Profile recent = ReaderProfileLogic.mostRecentSaved(list);
        assertNotNull(recent);
        assertEquals("ibu", recent.id);
    }

    @Test
    public void addAndRemoveCustomProfilesEnforcesMaxFiveAndProtectsDefaults() {
        List<ReaderProfileLogic.Profile> list =
                ReaderProfileLogic.seedInitial(false, 1, 1, 1000L);

        // Reject blank names and duplicate names (case-insensitive)
        assertNull(ReaderProfileLogic.tryAddProfile(list, "   ", 2000L));
        assertNull(ReaderProfileLogic.tryAddProfile(list, "bapak", 2000L));
        assertNull(ReaderProfileLogic.tryAddProfile(list, "IBU", 2000L));

        // Add up to 5 total profiles (Bapak, Ibu, Farhan, Adik, Kakek)
        list = ReaderProfileLogic.tryAddProfile(list, "  Farhan  ", 2001L);
        assertNotNull(list);
        assertEquals(3, list.size());
        assertEquals("Farhan", list.get(2).name);
        assertTrue(list.get(2).removable);

        list = ReaderProfileLogic.tryAddProfile(list, "Adik", 2002L);
        assertNotNull(list);
        list = ReaderProfileLogic.tryAddProfile(list, "Kakek", 2003L);
        assertNotNull(list);
        assertEquals(5, list.size());

        // 6th profile rejected (max 5)
        assertNull(ReaderProfileLogic.tryAddProfile(list, "Nenek", 2004L));

        // Default Bapak & Ibu cannot be removed
        List<ReaderProfileLogic.Profile> afterTryRemoveBapak =
                ReaderProfileLogic.removeProfile(list, "bapak");
        assertEquals(5, afterTryRemoveBapak.size());

        // Custom profile CAN be removed
        String farhanId = list.get(2).id;
        List<ReaderProfileLogic.Profile> afterRemoveFarhan =
                ReaderProfileLogic.removeProfile(list, farhanId);
        assertEquals(4, afterRemoveFarhan.size());
        assertNull(ReaderProfileLogic.findById(afterRemoveFarhan, farhanId));
    }

    @Test
    public void clampAndNormalizeSanitizesInvalidSurahAyahAndLongNames() {
        List<ReaderProfileLogic.Profile> list =
                ReaderProfileLogic.seedInitial(false, 1, 1, 1000L);
        list = ReaderProfileLogic.tryAddProfile(list, "Nama Pembaca Sangat Panjang Sekali", 2000L);
        assertNotNull(list);
        assertTrue(list.get(2).name.length() <= ReaderProfileLogic.MAX_NAME_LEN);

        list = ReaderProfileLogic.savePosition(list, "bapak", 999, -5, 3000L);
        ReaderProfileLogic.Profile bapak = ReaderProfileLogic.findById(list, "bapak");
        assertNotNull(bapak);
        assertEquals(114, bapak.surah);
        assertEquals(1, bapak.ayah);
    }
}
