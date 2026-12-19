package net.fabric.hex00.chatkeeper.client.chat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import net.fabric.hex00.chatkeeper.client.ChatKeeperClient;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class FavoritesManager {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type LIST_TYPE = new TypeToken<List<String>>() {
    }.getType();
    private static final Path FAVORITES_PATH = FabricLoader.getInstance()
            .getConfigDir()
            .resolve("chatkeeper_favorites.json");

    private static final FavoritesManager INSTANCE = new FavoritesManager();

    private final Set<String> favorites = new LinkedHashSet<>();
    private boolean loaded;

    private FavoritesManager() {
    }

    public static FavoritesManager getInstance() {
        return INSTANCE;
    }

    public synchronized void load() {
        this.favorites.clear();
        this.loaded = true;

        if (Files.notExists(FAVORITES_PATH)) {
            return;
        }

        try (Reader reader = Files.newBufferedReader(FAVORITES_PATH, StandardCharsets.UTF_8)) {
            List<String> list = GSON.fromJson(reader, LIST_TYPE);
            if (list != null) {
                for (String item : list) {
                    if (item != null && !item.isBlank()) {
                        this.favorites.add(normalizeKey(item));
                    }
                }
            }
        } catch (IOException | JsonSyntaxException e) {
            ChatKeeperClient.LOGGER.error("Failed to load favorites from {}", FAVORITES_PATH, e);
        }
    }

    public synchronized boolean isFavorite(@Nullable Path path) {
        this.ensureLoaded();
        String key = toRelativeKey(path);
        return key != null && this.favorites.contains(key);
    }

    public synchronized boolean toggleFavorite(@Nullable Path path) {
        this.ensureLoaded();
        String key = toRelativeKey(path);
        if (key == null) {
            return false;
        }

        boolean nowFavorite;
        if (!this.favorites.add(key)) {
            this.favorites.remove(key);
            nowFavorite = false;
        } else {
            nowFavorite = true;
        }
        this.save();
        return nowFavorite;
    }

    public synchronized void onMovedOrRenamed(@Nullable Path oldPath, @Nullable Path newPath) {
        this.ensureLoaded();
        String oldKey = toRelativeKey(oldPath);
        String newKey = toRelativeKey(newPath);
        if (oldKey == null || newKey == null || oldKey.equals(newKey)) {
            return;
        }

        String oldPrefix = oldKey + "/";
        boolean changed = false;
        Set<String> updated = new LinkedHashSet<>();

        for (String fav : this.favorites) {
            if (fav.equals(oldKey)) {
                updated.add(newKey);
                changed = true;
            } else if (fav.startsWith(oldPrefix)) {
                updated.add(newKey + fav.substring(oldKey.length()));
                changed = true;
            } else {
                updated.add(fav);
            }
        }

        if (changed) {
            this.favorites.clear();
            this.favorites.addAll(updated);
            this.save();
        }
    }

    public synchronized void onDeleted(@Nullable Path target) {
        this.ensureLoaded();
        String targetKey = toRelativeKey(target);
        if (targetKey == null) {
            return;
        }

        String prefix = targetKey + "/";
        boolean changed = this.favorites.removeIf(fav -> fav.equals(targetKey) || fav.startsWith(prefix));
        if (changed) {
            this.save();
        }
    }

    private void ensureLoaded() {
        if (!this.loaded) {
            this.load();
        }
    }

    private void save() {
        try {
            Files.createDirectories(FAVORITES_PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(FAVORITES_PATH, StandardCharsets.UTF_8)) {
                GSON.toJson(new ArrayList<>(this.favorites), LIST_TYPE, writer);
            }
        } catch (IOException e) {
            ChatKeeperClient.LOGGER.error("Failed to save favorites to {}", FAVORITES_PATH, e);
        }
    }

    @Nullable
    private static String toRelativeKey(@Nullable Path path) {
        if (path == null) {
            return null;
        }
        Path root = ChatLogReader.getSavesRootDir().toAbsolutePath().normalize();
        Path norm = path.toAbsolutePath().normalize();
        if (!norm.startsWith(root) || norm.equals(root)) {
            return null;
        }
        String rel = normalizeKey(root.relativize(norm).toString());
        return rel.isEmpty() ? null : rel;
    }

    private static String normalizeKey(String key) {
        return key.replace('\\', '/');
    }
}