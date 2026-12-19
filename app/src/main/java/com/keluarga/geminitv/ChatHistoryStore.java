package com.keluarga.geminitv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Ultra-lightweight JSON text chat history store with strict FIFO eviction
 * AND automatic 1 MB storage ceiling auto-clean so TV storage can never bloat.
 */
public final class ChatHistoryStore {

    public static final int DEFAULT_MAX_CHATS = 10;
    public static final int MAX_MESSAGES_PER_CHAT = 24;
    public static final long AUTO_CLEAN_MAX_BYTES = 1024L * 1024L;     // 1 MB hard ceiling
    public static final long AUTO_CLEAN_TARGET_BYTES = 768L * 1024L;   // trim down to <= 768 KB
    private static final int MAX_MESSAGE_CHARS = 6000;
    private static final int MAX_TITLE_CHARS = 48;

    public static final class ChatMessage {
        public final String role; // "user" or "model"
        public final String text;
        public final String modelId;
        public final boolean fallbackUsed;
        public final String mcpToolsUsed;
        public final long timestampMs;

        public ChatMessage(String role, String text, String modelId, boolean fallbackUsed, long timestampMs) {
            this(role, text, modelId, fallbackUsed, "", timestampMs);
        }

        public ChatMessage(
                String role,
                String text,
                String modelId,
                boolean fallbackUsed,
                String mcpToolsUsed,
                long timestampMs) {
            this.role = role;
            this.text = text;
            this.modelId = modelId == null ? "" : modelId;
            this.fallbackUsed = fallbackUsed;
            this.mcpToolsUsed = mcpToolsUsed == null ? "" : mcpToolsUsed;
            this.timestampMs = timestampMs;
        }
    }

    public static final class ChatThread {
        public final String id;
        public String title;
        public long createdAtMs;
        public long updatedAtMs;
        public String lastInteractionId;
        public String lastModelId;
        public final List<ChatMessage> messages = new ArrayList<>();

        public ChatThread(String id, String title, long createdAtMs) {
            this.id = id;
            this.title = title;
            this.createdAtMs = createdAtMs;
            this.updatedAtMs = createdAtMs;
            this.lastInteractionId = "";
            this.lastModelId = "";
        }
    }

    private final File storageFile;
    private final long autoCleanMaxBytes;
    private final long autoCleanTargetBytes;

    public ChatHistoryStore(File storageFile) {
        this(storageFile, AUTO_CLEAN_MAX_BYTES, AUTO_CLEAN_TARGET_BYTES);
    }

    public ChatHistoryStore(File storageFile, long autoCleanMaxBytes, long autoCleanTargetBytes) {
        this.storageFile = storageFile;
        this.autoCleanMaxBytes = Math.max(4096L, autoCleanMaxBytes);
        this.autoCleanTargetBytes = Math.max(2048L, Math.min(autoCleanTargetBytes, this.autoCleanMaxBytes));
    }

    public synchronized List<ChatThread> loadAll() {
        List<ChatThread> result = new ArrayList<>();
        if (storageFile == null || !storageFile.exists()) {
            return result;
        }
        String raw = readTextFile(storageFile);
        if (raw == null || raw.trim().isEmpty()) {
            return result;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                ChatThread t = new ChatThread(
                        o.optString("id", UUID.randomUUID().toString()),
                        o.optString("title", "Obrolan"),
                        o.optLong("createdAtMs", 0L));
                t.updatedAtMs = o.optLong("updatedAtMs", t.createdAtMs);
                t.lastInteractionId = o.optString("lastInteractionId", "");
                t.lastModelId = o.optString("lastModelId", "");
                JSONArray msgs = o.optJSONArray("messages");
                if (msgs != null) {
                    for (int j = 0; j < msgs.length(); j++) {
                        JSONObject m = msgs.optJSONObject(j);
                        if (m == null) {
                            continue;
                        }
                        t.messages.add(new ChatMessage(
                                m.optString("role", "user"),
                                m.optString("text", ""),
                                m.optString("modelId", ""),
                                m.optBoolean("fallbackUsed", false),
                                m.optString("mcpToolsUsed", ""),
                                m.optLong("timestampMs", 0L)));
                    }
                }
                result.add(t);
            }
        } catch (JSONException ignored) {
            return new ArrayList<>();
        }
        return result;
    }

    public synchronized ChatThread findById(String threadId) {
        if (threadId == null || threadId.isEmpty()) {
            return null;
        }
        for (ChatThread t : loadAll()) {
            if (threadId.equals(t.id)) {
                return t;
            }
        }
        return null;
    }

    public synchronized ChatThread recordTurn(
            String existingThreadId,
            String userText,
            String modelText,
            String usedModelId,
            String interactionId,
            boolean fallbackUsed,
            int maxChats,
            long nowMs) {
        return recordTurn(existingThreadId, userText, modelText, usedModelId, interactionId,
                fallbackUsed, "", maxChats, nowMs);
    }

    public synchronized ChatThread recordTurn(
            String existingThreadId,
            String userText,
            String modelText,
            String usedModelId,
            String interactionId,
            boolean fallbackUsed,
            String mcpToolsUsed,
            int maxChats,
            long nowMs) {
        String safeUser = trimTo(userText, MAX_MESSAGE_CHARS);
        String safeModel = trimTo(modelText, MAX_MESSAGE_CHARS);

        if (maxChats <= 0) {
            clearAll();
            ChatThread transientThread = new ChatThread(
                    existingThreadId != null && !existingThreadId.isEmpty()
                            ? existingThreadId
                            : UUID.randomUUID().toString(),
                    makeTitle(safeUser),
                    nowMs);
            transientThread.updatedAtMs = nowMs;
            transientThread.lastInteractionId = interactionId == null ? "" : interactionId;
            transientThread.lastModelId = usedModelId == null ? "" : usedModelId;
            transientThread.messages.add(new ChatMessage("user", safeUser, "", false, "", nowMs));
            transientThread.messages.add(new ChatMessage("model", safeModel, usedModelId, fallbackUsed, mcpToolsUsed, nowMs));
            return transientThread;
        }

        List<ChatThread> threads = loadAll();
        ChatThread target = null;
        if (existingThreadId != null && !existingThreadId.isEmpty()) {
            for (int i = 0; i < threads.size(); i++) {
                if (existingThreadId.equals(threads.get(i).id)) {
                    target = threads.remove(i);
                    break;
                }
            }
        }
        if (target == null) {
            String newId = (existingThreadId != null && !existingThreadId.isEmpty())
                    ? existingThreadId
                    : UUID.randomUUID().toString();
            target = new ChatThread(newId, makeTitle(safeUser), nowMs);
        }

        target.updatedAtMs = nowMs;
        target.lastInteractionId = interactionId == null ? "" : interactionId;
        target.lastModelId = usedModelId == null ? "" : usedModelId;
        target.messages.add(new ChatMessage("user", safeUser, "", false, "", nowMs));
        target.messages.add(new ChatMessage("model", safeModel, usedModelId, fallbackUsed, mcpToolsUsed, nowMs));

        while (target.messages.size() > MAX_MESSAGES_PER_CHAT) {
            target.messages.remove(0);
        }

        threads.add(0, target);
        while (threads.size() > maxChats) {
            threads.remove(threads.size() - 1);
        }

        saveAllWithAutoClean(threads);
        return target;
    }

    public synchronized boolean autoCleanIfOversized() {
        if (getStorageSizeBytes() <= autoCleanMaxBytes) {
            return false;
        }
        List<ChatThread> threads = loadAll();
        saveAllWithAutoClean(threads);
        return true;
    }

    public synchronized void trimToLimit(int maxChats) {
        if (maxChats <= 0) {
            clearAll();
            return;
        }
        List<ChatThread> threads = loadAll();
        boolean changed = false;
        while (threads.size() > maxChats) {
            threads.remove(threads.size() - 1);
            changed = true;
        }
        if (changed || getStorageSizeBytes() > autoCleanMaxBytes) {
            saveAllWithAutoClean(threads);
        }
    }

    public synchronized void clearAll() {
        if (storageFile != null && storageFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            storageFile.delete();
        }
    }

    public synchronized long getStorageSizeBytes() {
        if (storageFile == null || !storageFile.exists()) {
            return 0L;
        }
        return storageFile.length();
    }

    public static String formatStorageSize(long bytes) {
        if (bytes <= 0L) {
            return "0 KB";
        }
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        }
        long kb = Math.max(1L, (bytes + 1023L) / 1024L);
        return kb + " KB";
    }

    public static String buildCompactContextPrompt(ChatThread thread, String newUserPrompt, int maxPriorTurns) {
        if (thread == null || thread.messages.isEmpty()) {
            return newUserPrompt;
        }
        int maxMsgs = Math.max(2, maxPriorTurns * 2);
        int start = Math.max(0, thread.messages.size() - maxMsgs);
        StringBuilder sb = new StringBuilder();
        sb.append("Ringkasan percakapan sebelumnya:\n");
        for (int i = start; i < thread.messages.size(); i++) {
            ChatMessage m = thread.messages.get(i);
            sb.append("user".equals(m.role) ? "Pengguna: " : "Gemini: ");
            sb.append(trimTo(m.text.replace('\n', ' '), 320)).append('\n');
        }
        sb.append("\nPertanyaan lanjutan sekarang:\n").append(newUserPrompt);
        return sb.toString();
    }

    private void saveAllWithAutoClean(List<ChatThread> threads) {
        String json = serializeThreads(threads);
        if (json == null) {
            return;
        }
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > autoCleanMaxBytes) {
            // Auto-clean: drop oldest threads until under targetBytes
            while (threads.size() > 1 && bytes.length > autoCleanTargetBytes) {
                threads.remove(threads.size() - 1);
                json = serializeThreads(threads);
                if (json == null) {
                    return;
                }
                bytes = json.getBytes(StandardCharsets.UTF_8);
            }
            // If even 1 remaining thread exceeds targetBytes, prune its oldest messages
            if (!threads.isEmpty() && bytes.length > autoCleanTargetBytes) {
                ChatThread newest = threads.get(0);
                while (newest.messages.size() > 2 && bytes.length > autoCleanTargetBytes) {
                    newest.messages.remove(0);
                    json = serializeThreads(threads);
                    if (json == null) {
                        return;
                    }
                    bytes = json.getBytes(StandardCharsets.UTF_8);
                }
            }
        }
        writeBytesFile(storageFile, bytes);
    }

    private static String serializeThreads(List<ChatThread> threads) {
        JSONArray arr = new JSONArray();
        try {
            for (ChatThread t : threads) {
                JSONObject o = new JSONObject();
                o.put("id", t.id);
                o.put("title", t.title);
                o.put("createdAtMs", t.createdAtMs);
                o.put("updatedAtMs", t.updatedAtMs);
                o.put("lastInteractionId", t.lastInteractionId);
                o.put("lastModelId", t.lastModelId);
                JSONArray msgs = new JSONArray();
                for (ChatMessage m : t.messages) {
                    JSONObject mo = new JSONObject();
                    mo.put("role", m.role);
                    mo.put("text", m.text);
                    mo.put("modelId", m.modelId);
                    mo.put("fallbackUsed", m.fallbackUsed);
                    if (!m.mcpToolsUsed.isEmpty()) {
                        mo.put("mcpToolsUsed", m.mcpToolsUsed);
                    }
                    mo.put("timestampMs", m.timestampMs);
                    msgs.put(mo);
                }
                o.put("messages", msgs);
                arr.put(o);
            }
        } catch (JSONException ignored) {
            return null;
        }
        return arr.toString();
    }

    public static String makeTitle(String prompt) {
        if (prompt == null) {
            return "Obrolan Baru";
        }
        String single = prompt.replace('\n', ' ').trim().replaceAll("\\s+", " ");
        if (single.isEmpty()) {
            return "Obrolan Baru";
        }
        if (single.length() <= MAX_TITLE_CHARS) {
            return single;
        }
        return single.substring(0, MAX_TITLE_CHARS - 1).trim() + "…";
    }

    private static String trimTo(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        if (t.length() <= max) {
            return t;
        }
        return t.substring(0, max - 1) + "…";
    }

    private static String readTextFile(File file) {
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buf = new byte[(int) Math.min(file.length(), 4 * 1024 * 1024)];
            int read = 0;
            while (read < buf.length) {
                int n = fis.read(buf, read, buf.length - read);
                if (n <= 0) {
                    break;
                }
                read += n;
            }
            return new String(buf, 0, read, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return null;
        }
    }

    private static void writeBytesFile(File file, byte[] bytes) {
        if (file == null || bytes == null) {
            return;
        }
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(bytes);
            fos.flush();
        } catch (IOException ignored) {
            return;
        }
        if (!tmp.renameTo(file)) {
            try (FileOutputStream fos = new FileOutputStream(file)) {
                fos.write(bytes);
                fos.flush();
            } catch (IOException ignored) {
                // ignore
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }
}
