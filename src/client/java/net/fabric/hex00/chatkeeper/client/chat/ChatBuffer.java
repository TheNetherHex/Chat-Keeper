package net.fabric.hex00.chatkeeper.client.chat;

import net.fabric.hex00.chatkeeper.client.config.ChatKeeperConfig;
import net.minecraft.client.GuiMessage;
import org.jetbrains.annotations.Nullable;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class ChatBuffer {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Pattern INVALID_WINDOWS_CHARS = Pattern.compile("[\\\\/:*?\"<>|]");

    private static final ChatBuffer INSTANCE = new ChatBuffer();

    private final List<ChatEntry> entries = new ArrayList<>();
    private final Map<GuiMessage, ChatEntry> messageToEntry = new IdentityHashMap<>();
    private ConnectionType connectionType = ConnectionType.MULTIPLAYER;
    private String targetName = "unknown";

    private ChatBuffer() {
    }

    public static ChatBuffer getInstance() {
        return INSTANCE;
    }

    public synchronized void setConnectionContext(ConnectionType type, String rawTargetName) {
        this.connectionType = type != null ? type : ConnectionType.MULTIPLAYER;
        this.targetName = sanitizeFileName(rawTargetName);
    }

    public synchronized void addMessage(String text) {
        addMessageAndGet(text);
    }

    @Nullable
    public synchronized ChatEntry addMessageAndGet(String text) {
        if (text == null) {
            return null;
        }
        String timestamp = LocalTime.now().format(TIME_FORMATTER);
        ChatEntry entry = new ChatEntry(timestamp, text);
        entries.add(entry);

        int maxMessages = Math.max(1, ChatKeeperConfig.getInstance().maxBufferMessages);
        while (entries.size() > maxMessages) {
            ChatEntry removed = entries.remove(0);
            messageToEntry.values().removeIf(val -> val == removed);
        }

        return entry;
    }

    public synchronized void linkGuiMessage(@Nullable GuiMessage guiMessage, @Nullable ChatEntry entry) {
        if (guiMessage != null && entry != null) {
            messageToEntry.put(guiMessage, entry);
        }
    }

    @Nullable
    public synchronized ChatEntry getEntryForMessage(@Nullable GuiMessage guiMessage) {
        if (guiMessage == null) {
            return null;
        }
        return messageToEntry.get(guiMessage);
    }

    public synchronized boolean isEmpty() {
        return entries.isEmpty();
    }

    public synchronized List<ChatEntry> getEntriesSnapshot() {
        return List.copyOf(entries);
    }

    public synchronized ConnectionType getConnectionType() {
        return connectionType;
    }

    public synchronized String getTargetName() {
        return targetName;
    }

    public synchronized void clear() {
        entries.clear();
        messageToEntry.clear();
        connectionType = ConnectionType.MULTIPLAYER;
        targetName = "unknown";
    }

    public static String sanitizeFileName(String name) {
        if (name == null || name.isBlank()) {
            return "unknown";
        }
        String sanitized = INVALID_WINDOWS_CHARS.matcher(name.trim()).replaceAll("_");
        return sanitized.isBlank() ? "unknown" : sanitized;
    }

    public enum ConnectionType {
        SINGLEPLAYER("singleplayer"),
        MULTIPLAYER("multiplayer");

        private final String folderName;

        ConnectionType(String folderName) {
            this.folderName = folderName;
        }

        public String getFolderName() {
            return folderName;
        }
    }
}