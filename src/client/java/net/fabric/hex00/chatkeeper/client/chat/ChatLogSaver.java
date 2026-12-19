package net.fabric.hex00.chatkeeper.client.chat;

import net.fabric.hex00.chatkeeper.client.ChatKeeperClient;
import net.fabric.hex00.chatkeeper.client.config.ChatKeeperConfig;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class ChatLogSaver {

    private static final DateTimeFormatter FILE_NAME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final String SAVES_ROOT_DIR = "chat_saves";

    private ChatLogSaver() {
    }

    @Nullable
    public static Path save(
            List<ChatEntry> entries,
            ChatBuffer.ConnectionType connectionType,
            String targetName
    ) {
        if (entries == null || entries.isEmpty()) {
            return null;
        }

        String safeTargetName = ChatBuffer.sanitizeFileName(targetName);
        String baseFileName = FILE_NAME_FORMATTER.format(LocalDateTime.now());

        Path gameDir = FabricLoader.getInstance().getGameDir();
        Path relativeDir = Path.of(SAVES_ROOT_DIR, connectionType.getFolderName(), safeTargetName);
        Path targetDir = gameDir.resolve(relativeDir);

        try {
            Files.createDirectories(targetDir);

            Path targetFile = resolveUniqueFilePath(targetDir, baseFileName);
            boolean includeTimestamps = ChatKeeperConfig.getInstance().includeTimestamps;

            try (BufferedWriter writer = Files.newBufferedWriter(targetFile, StandardCharsets.UTF_8)) {
                for (ChatEntry entry : entries) {
                    if (includeTimestamps) {
                        writer.write("[" + entry.timestamp() + "] " + entry.text());
                    } else {
                        writer.write(entry.text());
                    }
                    writer.newLine();
                }
            }

            return gameDir.relativize(targetFile);
        } catch (IOException e) {
            ChatKeeperClient.LOGGER.error("Failed to save chat log into {}", targetDir, e);
            return null;
        }
    }

    private static Path resolveUniqueFilePath(Path targetDir, String baseFileName) {
        Path candidate = targetDir.resolve(baseFileName + ".txt");
        int suffix = 1;
        while (Files.exists(candidate)) {
            candidate = targetDir.resolve(baseFileName + "_" + suffix + ".txt");
            suffix++;
        }
        return candidate;
    }
}