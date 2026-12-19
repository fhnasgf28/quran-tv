package com.keluarga.geminitv;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ChatHistoryAndActionsTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void historyStoreEnforcesMax10FifoAndTinyFootprint() throws Exception {
        File file = new File(tmp.getRoot(), "gemini_history.json");
        ChatHistoryStore store = new ChatHistoryStore(file);

        for (int i = 1; i <= 13; i++) {
            store.recordTurn(
                    null,
                    "Pertanyaan ke " + i,
                    "Jawaban ringkas untuk pertanyaan ke " + i,
                    "gemini-4-hydrogen",
                    "v1_id_" + i,
                    false,
                    ChatHistoryStore.DEFAULT_MAX_CHATS,
                    1000L * i);
        }

        List<ChatHistoryStore.ChatThread> all = store.loadAll();
        assertEquals(10, all.size());
        // Most recent sits at index 0, oldest (1, 2, 3) evicted.
        assertEquals("Pertanyaan ke 13", all.get(0).title);
        assertEquals("Pertanyaan ke 4", all.get(9).title);
        assertTrue("10 chats should stay tiny (< 20 KB)", store.getStorageSizeBytes() < 20_000L);
    }

    @Test
    public void historyStoreUpdatesExistingThreadAndBuildsCompactContext() throws Exception {
        File file = new File(tmp.getRoot(), "gemini_history.json");
        ChatHistoryStore store = new ChatHistoryStore(file);

        ChatHistoryStore.ChatThread first = store.recordTurn(
                null, "Resep wedang jahe", "Rebus 2 ruas jahe dengan serai.",
                "gemini-4-hydrogen", "v1_1", false, 10, 1000L);
        ChatHistoryStore.ChatThread second = store.recordTurn(
                first.id, "Boleh tambah madu?", "Boleh, tambahkan madu saat hangat.",
                "gemini-3.5-flash-lite", "v1_2", true, 10, 2000L);

        assertEquals(1, store.loadAll().size());
        assertEquals(4, second.messages.size());
        assertTrue(second.messages.get(3).fallbackUsed);

        String ctxPrompt = ChatHistoryStore.buildCompactContextPrompt(second, "Berapa sendok?", 2);
        assertTrue(ctxPrompt.contains("Resep wedang jahe"));
        assertTrue(ctxPrompt.contains("Boleh tambah madu?"));
        assertTrue(ctxPrompt.contains("Berapa sendok?"));
    }

    @Test
    public void historyStoreDisablingClearsFile() throws Exception {
        File file = new File(tmp.getRoot(), "gemini_history.json");
        ChatHistoryStore store = new ChatHistoryStore(file);
        store.recordTurn(null, "Halo", "Hai!", "gemini-4-hydrogen", "v1_1", false, 10, 1000L);
        assertTrue(store.getStorageSizeBytes() > 0);

        store.trimToLimit(0);
        assertEquals(0L, store.getStorageSizeBytes());
        assertEquals(0, store.loadAll().size());
    }

    @Test
    public void localTvActionsDetectsFamilyCommandsAccurately() {
        LocalTvActions.Action quran = LocalTvActions.detect("Buka Al-Qur'an dong");
        assertNotNull(quran);
        assertEquals(LocalTvActions.ActionType.OPEN_QURAN, quran.type);

        LocalTvActions.Action yt = LocalTvActions.detect("Putar ceramah Ustadz Adi Hidayat di YouTube TV");
        assertNotNull(yt);
        assertEquals(LocalTvActions.ActionType.SEARCH_YOUTUBE, yt.type);
        assertEquals("ceramah Ustadz Adi Hidayat", yt.query);

        LocalTvActions.Action vol = LocalTvActions.detect("Tolong kecilkan suara");
        assertNotNull(vol);
        assertEquals(LocalTvActions.ActionType.VOLUME_DOWN, vol.type);

        LocalTvActions.Action normalQuestion = LocalTvActions.detect("Resep wedang jahe hangat untuk masuk angin");
        assertNull(normalQuestion);
    }

    @Test
    public void historyStoreAutoCleansWhenExceedingByteCeilingAndPreservesMcpTools() {
        File file = new File(tmp.getRoot(), "gemini_history_autoclean.json");
        ChatHistoryStore store = new ChatHistoryStore(file, 4500L, 3000L);

        StringBuilder bigBlock = new StringBuilder();
        for (int i = 0; i < 45; i++) {
            bigBlock.append("Ringkasan status homelab sehat dan ringan. ");
        }
        String bigAnswer = bigBlock.toString(); // ~1935 chars each (~2280 B/thread)

        for (int i = 1; i <= 5; i++) {
            store.recordTurn(
                    null,
                    "Cek server ke " + i,
                    bigAnswer,
                    "deepseek-v4.1-flash-hmx",
                    "resp_" + i,
                    false,
                    "sys_info, git_status",
                    10,
                    1000L * i);
        }

        assertTrue("File must never exceed 4500-byte ceiling, got " + store.getStorageSizeBytes(),
                store.getStorageSizeBytes() <= 4500L);
        List<ChatHistoryStore.ChatThread> remaining = store.loadAll();
        assertTrue("Oldest threads should have been auto-cleaned (expected <= 2, got " + remaining.size() + ")",
                remaining.size() <= 2);
        assertEquals("Cek server ke 5", remaining.get(0).title);
        assertEquals("sys_info, git_status", remaining.get(0).messages.get(1).mcpToolsUsed);
        assertEquals("1.0 MB", ChatHistoryStore.formatStorageSize(ChatHistoryStore.AUTO_CLEAN_MAX_BYTES));
    }

    @Test
    public void historyStoreAutoCleanPrunesOldMessagesInSingleHugeThread() {
        File file = new File(tmp.getRoot(), "gemini_history_single_big.json");
        ChatHistoryStore store = new ChatHistoryStore(file, 4500L, 3000L);

        StringBuilder mediumBlock = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            mediumBlock.append("Detail jawaban panjang di TV. ");
        }
        String body = mediumBlock.toString(); // ~600 chars (~700 B/turn)

        String threadId = null;
        for (int i = 1; i <= 10; i++) {
            ChatHistoryStore.ChatThread t = store.recordTurn(
                    threadId,
                    "Lanjutan nomor " + i,
                    "Jawaban " + i + ": " + body,
                    "gpt-6-luna",
                    "resp_single_" + i,
                    false,
                    "",
                    10,
                    2000L * i);
            threadId = t.id;
            assertTrue("Turn " + i + " exceeded 4500-byte ceiling: " + store.getStorageSizeBytes(),
                    store.getStorageSizeBytes() <= 4500L);
        }

        List<ChatHistoryStore.ChatThread> loaded = store.loadAll();
        assertEquals(1, loaded.size());
        List<ChatHistoryStore.ChatMessage> msgs = loaded.get(0).messages;
        assertTrue("Old messages must have been pruned below 20, got " + msgs.size(), msgs.size() < 20);
        assertTrue(msgs.size() >= 2);
        assertTrue(msgs.get(msgs.size() - 1).text.startsWith("Jawaban 10:"));
    }
}
