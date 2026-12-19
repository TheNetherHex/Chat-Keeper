package net.fabric.hex00.chatkeeper.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import net.fabric.hex00.chatkeeper.client.ChatKeeperClient;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class ChatKeeperConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("chatkeeper.json");

    private static ChatKeeperConfig instance = new ChatKeeperConfig();

    public boolean autoSaveOnDisconnect = false;
    public boolean showToastNotifications = true;
    public boolean includeTimestamps = true;
    public int maxBufferMessages = 5000;

    public static ChatKeeperConfig getInstance() {
        return instance;
    }

    public static void load() {
        if (Files.notExists(CONFIG_PATH)) {
            instance = new ChatKeeperConfig();
            save();
            return;
        }

        try (Reader reader = Files.newBufferedReader(CONFIG_PATH, StandardCharsets.UTF_8)) {
            ChatKeeperConfig loaded = GSON.fromJson(reader, ChatKeeperConfig.class);
            if (loaded != null) {
                loaded.maxBufferMessages = Math.max(100, Math.min(100000, loaded.maxBufferMessages));
                instance = loaded;
            } else {
                instance = new ChatKeeperConfig();
                save();
            }
        } catch (IOException | JsonSyntaxException e) {
            ChatKeeperClient.LOGGER.error("Failed to load config from {}, using defaults", CONFIG_PATH, e);
            instance = new ChatKeeperConfig();
        }
    }

    public static void save() {
        instance.maxBufferMessages = Math.max(100, Math.min(100000, instance.maxBufferMessages));
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(CONFIG_PATH, StandardCharsets.UTF_8)) {
                GSON.toJson(instance, writer);
            }
        } catch (IOException e) {
            ChatKeeperClient.LOGGER.error("Failed to save config to {}", CONFIG_PATH, e);
        }
    }
}