package com.Plumbiller.publicaddon.chat;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.util.FileManager;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;


public final class ChatStorage {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private ChatStorage() {
    }

    public static class LocalIdentity {
        public String username;
        public String usernameLower;
        public String publicKey;
        public String privateKey;
        public String fingerprint;
        public int keyBits = 2048;
        public long createdAt;
    }

    public static class TrustedKeyEntry {
        public String usernameLower;
        public String publicKey;
        public String fingerprint;
        public long firstSeen;
        public boolean keyChangedWarning;
    }

    public static class StoredMessage {
        public String id;
        public String chatId;
        public String chatType;
        public String sender;
        public String senderLower;
        public String content;
        public String mapShareJson;
        public long timestamp;
        public long displayOrder;
        public String replyToSender;
        public String replyToPreview;
        public boolean signatureVerified = true;
        /** Hash of the sender's signature: the same message sent again under a new id is dropped. */
        public String signatureHash;
        public boolean fromMe;
        public transient MapShareCodec.MapSharePayload cachedSharePayload;
        public transient boolean sharePayloadChecked;
    }

    public static class StoredChat {
        public String chatId;
        public String chatType;
        public String title;
        public String otherUsernameLower;
        public String createdBy;
        public long lastActivity;
        public int unreadCount;
        public List<StoredMessage> messages = new ArrayList<>();
    }

    public static Path getChatRootDir() {
        return FileManager.getSubDir("PlumbillerChat");
    }

    public static Path getIdentityFile() {
        return getChatRootDir().resolve("identity.json");
    }

    public static Path getTrustedKeysFile() {
        return getChatRootDir().resolve("known_keys.json");
    }

    public static Path getHistoryFile() {
        return getChatRootDir().resolve("chat_history.json");
    }

    public static Path getBlockedUsersFile() {
        return getChatRootDir().resolve("blocked_users.json");
    }

    public static Path getBackupsDir() {
        Path dir = getChatRootDir().resolve("backups");
        try {
            if (!Files.exists(dir)) Files.createDirectories(dir);
        } catch (Exception ignored) {
        }
        return dir;
    }

    public static synchronized LocalIdentity loadIdentity() {
        try {
            Path file = getIdentityFile();
            if (!Files.exists(file)) return null;
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            LocalIdentity id = GSON.fromJson(raw, LocalIdentity.class);
            if (id == null || id.username == null || id.privateKey == null || id.publicKey == null) {
                return null;
            }
            if (id.usernameLower == null) {
                id.usernameLower = id.username.toLowerCase(Locale.ROOT);
            }
            return id;
        } catch (Exception e) {
            Main.LOG.error("Failed to load PlumbillerChat identity", e);
            return null;
        }
    }

    public static synchronized void saveIdentity(LocalIdentity identity) {
        try {
            writePrivate(getIdentityFile(), GSON.toJson(identity));
        } catch (Exception e) {
            Main.LOG.error("Failed to save PlumbillerChat identity", e);
        }
    }

    /** Writes a file with the private key: on Linux and macOS only the owner can read it. */
    private static void writePrivate(Path file, String content) throws IOException {
        if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Set<PosixFilePermission> owner = PosixFilePermissions.fromString("rw-------");
            if (!Files.exists(file)) {
                Files.createFile(file, PosixFilePermissions.asFileAttribute(owner));
            } else {
                Files.setPosixFilePermissions(file, owner);
            }
        }
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    public static synchronized Path exportIdentityBackup(LocalIdentity identity) {
        try {
            String fileName = "plumbillerchat-key-" + identity.usernameLower + "-" + System.currentTimeMillis() + ".json";
            Path out = getBackupsDir().resolve(fileName);
            writePrivate(out, GSON.toJson(identity));
            return out;
        } catch (Exception e) {
            Main.LOG.error("Failed to export identity backup", e);
            return null;
        }
    }

    public static synchronized Map<String, TrustedKeyEntry> loadTrustedKeys() {
        try {
            Path file = getTrustedKeysFile();
            if (!Files.exists(file)) return new HashMap<>();
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            Type type = new TypeToken<Map<String, TrustedKeyEntry>>() {}.getType();
            Map<String, TrustedKeyEntry> map = GSON.fromJson(raw, type);
            return map != null ? map : new HashMap<>();
        } catch (Exception e) {
            Main.LOG.error("Failed to load trusted keys", e);
            return new HashMap<>();
        }
    }

    public static synchronized void saveTrustedKeys(Map<String, TrustedKeyEntry> map) {
        try {
            Files.writeString(getTrustedKeysFile(), GSON.toJson(map), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Main.LOG.error("Failed to save trusted keys", e);
        }
    }

    public static synchronized Map<String, StoredChat> loadHistory() {
        try {
            Path file = getHistoryFile();
            if (!Files.exists(file)) return new LinkedHashMap<>();
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            Type type = new TypeToken<Map<String, StoredChat>>() {}.getType();
            Map<String, StoredChat> map = GSON.fromJson(raw, type);
            return map != null ? map : new LinkedHashMap<>();
        } catch (Exception e) {
            Main.LOG.error("Failed to load chat history", e);
            return new LinkedHashMap<>();
        }
    }

    public static synchronized void saveHistory(Map<String, StoredChat> chats) {
        try {
            Files.writeString(getHistoryFile(), GSON.toJson(chats), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Main.LOG.error("Failed to save chat history", e);
        }
    }

    public static synchronized Set<String> loadBlockedUsers() {
        try {
            Path file = getBlockedUsersFile();
            if (!Files.exists(file)) return new LinkedHashSet<>();
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            Type type = new TypeToken<LinkedHashSet<String>>() {}.getType();
            Set<String> set = GSON.fromJson(raw, type);
            if (set == null) return new LinkedHashSet<>();
            Set<String> normalized = new LinkedHashSet<>();
            for (String s : set) {
                if (s != null && !s.isBlank()) {
                    normalized.add(s.trim().toLowerCase(Locale.ROOT));
                }
            }
            return normalized;
        } catch (Exception e) {
            Main.LOG.error("Failed to load blocked users", e);
            return new LinkedHashSet<>();
        }
    }

    public static synchronized void saveBlockedUsers(Collection<String> blocked) {
        try {
            Set<String> clean = new LinkedHashSet<>();
            if (blocked != null) {
                for (String s : blocked) {
                    if (s != null && !s.isBlank()) {
                        clean.add(s.trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
            Files.writeString(getBlockedUsersFile(), GSON.toJson(clean), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Main.LOG.error("Failed to save blocked users", e);
        }
    }
}
