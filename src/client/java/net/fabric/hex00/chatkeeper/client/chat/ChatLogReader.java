package net.fabric.hex00.chatkeeper.client.chat;

import net.fabric.hex00.chatkeeper.client.ChatKeeperClient;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class ChatLogReader {

    private static final String SAVES_ROOT_DIR = "chat_saves";
    private static final Pattern INVALID_WINDOWS_CHARS = Pattern.compile("[\\\\/:*?\"<>|]");

    private ChatLogReader() {
    }

    public static Path getSavesRootDir() {
        return FabricLoader.getInstance().getGameDir().resolve(SAVES_ROOT_DIR).toAbsolutePath().normalize();
    }

    public static boolean isProtectedPath(@Nullable Path path) {
        if (path == null) {
            return true;
        }
        Path norm = path.toAbsolutePath().normalize();
        Path root = getSavesRootDir();
        return norm.equals(root)
                || norm.equals(root.resolve("singleplayer"))
                || norm.equals(root.resolve("multiplayer"));
    }

    public static FolderNode scanTree() {
        Path root = getSavesRootDir();
        if (!Files.isDirectory(root)) {
            return new FolderNode(root, root.getFileName().toString(), -1, true, List.of(), List.of());
        }
        return scanFolder(root, -1, CategoryHint.NONE);
    }

    private static FolderNode scanFolder(Path dir, int depth, CategoryHint hint) {
        List<FolderNode> subFolders = new ArrayList<>();
        List<LogFileEntry> files = new ArrayList<>();

        try (Stream<Path> stream = Files.list(dir)) {
            for (Path child : stream.toList()) {
                if (Files.isDirectory(child)) {
                    String name = child.getFileName().toString();
                    CategoryHint childHint = hint;
                    if (depth == -1) {
                        if ("singleplayer".equalsIgnoreCase(name)) {
                            childHint = CategoryHint.SINGLEPLAYER;
                        } else if ("multiplayer".equalsIgnoreCase(name)) {
                            childHint = CategoryHint.MULTIPLAYER;
                        } else {
                            childHint = CategoryHint.CUSTOM;
                        }
                    }
                    subFolders.add(scanFolder(child, depth + 1, childHint));
                } else if (Files.isRegularFile(child)
                        && child.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".txt")) {
                    try {
                        long lastModified = Files.getLastModifiedTime(child).toMillis();
                        String sourceName = dir.getFileName() != null ? dir.getFileName().toString() : "";
                        boolean isSingleplayer = hint == CategoryHint.SINGLEPLAYER;
                        files.add(new LogFileEntry(
                                isSingleplayer,
                                hint,
                                sourceName,
                                child.getFileName().toString(),
                                child.toAbsolutePath().normalize(),
                                depth + 1,
                                lastModified
                        ));
                    } catch (IOException e) {
                        ChatKeeperClient.LOGGER.error("Failed to read metadata for {}", child, e);
                    }
                }
            }
        } catch (IOException e) {
            ChatKeeperClient.LOGGER.error("Failed to scan directory {}", dir, e);
        }

        subFolders.sort((a, b) -> {
            if (depth == -1) {
                int pa = a.sortPriority();
                int pb = b.sortPriority();
                if (pa != pb) {
                    return Integer.compare(pa, pb);
                }
            }
            return a.name().compareToIgnoreCase(b.name());
        });

        files.sort(Comparator.comparingLong(LogFileEntry::lastModified).reversed());

        String folderName = dir.getFileName() != null ? dir.getFileName().toString() : SAVES_ROOT_DIR;
        boolean isProtected = isProtectedPath(dir);
        return new FolderNode(dir.toAbsolutePath().normalize(), folderName, depth, isProtected, subFolders, files);
    }

    @Nullable
    public static LogFileEntry findFileByPath(FolderNode node, @Nullable Path targetPath) {
        if (targetPath == null) {
            return null;
        }
        Path norm = targetPath.toAbsolutePath().normalize();
        for (LogFileEntry file : node.files()) {
            if (file.path().equals(norm)) {
                return file;
            }
        }
        for (FolderNode sub : node.subFolders()) {
            LogFileEntry found = findFileByPath(sub, norm);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    public static String sanitizeInputName(@Nullable String rawName) {
        if (rawName == null) {
            return "";
        }
        String cleaned = INVALID_WINDOWS_CHARS.matcher(rawName.trim()).replaceAll("_").trim();
        while (cleaned.endsWith(".")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
        }
        if (cleaned.equals(".") || cleaned.equals("..")) {
            return "";
        }
        return cleaned;
    }

    public static OperationResult createFolder(@Nullable Path parentDir, @Nullable String rawName) {
        Path parent = (parentDir != null ? parentDir : getSavesRootDir()).toAbsolutePath().normalize();
        String cleanName = sanitizeInputName(rawName);
        if (cleanName.isEmpty()) {
            return new OperationResult(OperationStatus.INVALID_NAME, null);
        }

        try {
            Files.createDirectories(parent);
            Path newDir = parent.resolve(cleanName).normalize();
            if (Files.exists(newDir)) {
                return new OperationResult(OperationStatus.ALREADY_EXISTS, null);
            }
            Files.createDirectory(newDir);
            return new OperationResult(OperationStatus.SUCCESS, newDir);
        } catch (IOException e) {
            ChatKeeperClient.LOGGER.error("Failed to create folder {} in {}", cleanName, parent, e);
            return new OperationResult(OperationStatus.IO_ERROR, null);
        }
    }

    public static OperationResult rename(@Nullable Path target, @Nullable String rawNewName, boolean isFile) {
        if (target == null || !Files.exists(target) || isProtectedPath(target)) {
            return new OperationResult(OperationStatus.PROTECTED_OR_INVALID, null);
        }

        String cleanName = sanitizeInputName(rawNewName);
        if (cleanName.isEmpty()) {
            return new OperationResult(OperationStatus.INVALID_NAME, null);
        }

        if (isFile) {
            if (cleanName.toLowerCase(Locale.ROOT).endsWith(".txt")) {
                String stem = cleanName.substring(0, cleanName.length() - 4).trim();
                while (stem.endsWith(".")) {
                    stem = stem.substring(0, stem.length() - 1).trim();
                }
                if (stem.isEmpty()) {
                    return new OperationResult(OperationStatus.INVALID_NAME, null);
                }
                cleanName = stem + ".txt";
            } else {
                cleanName = cleanName + ".txt";
            }
        }

        Path normTarget = target.toAbsolutePath().normalize();
        Path parent = normTarget.getParent();
        if (parent == null) {
            return new OperationResult(OperationStatus.PROTECTED_OR_INVALID, null);
        }

        Path dest = parent.resolve(cleanName).normalize();
        try {
            if (normTarget.getFileName().toString().equals(cleanName)) {
                return new OperationResult(OperationStatus.SUCCESS, normTarget);
            }
            if (Files.exists(dest) && !Files.isSameFile(normTarget, dest)) {
                return new OperationResult(OperationStatus.ALREADY_EXISTS, null);
            }
            Files.move(normTarget, dest);
            FavoritesManager.getInstance().onMovedOrRenamed(normTarget, dest);
            return new OperationResult(OperationStatus.SUCCESS, dest);
        } catch (IOException e) {
            ChatKeeperClient.LOGGER.error("Failed to rename {} to {}", normTarget, dest, e);
            return new OperationResult(OperationStatus.IO_ERROR, null);
        }
    }

    public static OperationResult move(@Nullable Path source, @Nullable Path targetDir) {
        if (source == null || targetDir == null || !Files.exists(source) || isProtectedPath(source)) {
            return new OperationResult(OperationStatus.PROTECTED_OR_INVALID, null);
        }

        Path normSource = source.toAbsolutePath().normalize();
        Path normTargetDir = targetDir.toAbsolutePath().normalize();

        try {
            Files.createDirectories(normTargetDir);
            if (!Files.isDirectory(normTargetDir)) {
                return new OperationResult(OperationStatus.PROTECTED_OR_INVALID, null);
            }

            if (Files.isDirectory(normSource) && normTargetDir.startsWith(normSource)) {
                return new OperationResult(OperationStatus.PROTECTED_OR_INVALID, null);
            }

            Path dest = normTargetDir.resolve(normSource.getFileName()).normalize();
            if (dest.equals(normSource)) {
                return new OperationResult(OperationStatus.SUCCESS, normSource);
            }
            if (Files.exists(dest)) {
                return new OperationResult(OperationStatus.ALREADY_EXISTS, null);
            }

            Files.move(normSource, dest);
            FavoritesManager.getInstance().onMovedOrRenamed(normSource, dest);
            return new OperationResult(OperationStatus.SUCCESS, dest);
        } catch (IOException e) {
            ChatKeeperClient.LOGGER.error("Failed to move {} into {}", normSource, normTargetDir, e);
            return new OperationResult(OperationStatus.IO_ERROR, null);
        }
    }

    public static boolean delete(@Nullable Path target) {
        if (target == null || !Files.exists(target) || isProtectedPath(target)) {
            return false;
        }

        Path normTarget = target.toAbsolutePath().normalize();
        try {
            if (Files.isDirectory(normTarget)) {
                try (Stream<Path> walk = Files.walk(normTarget)) {
                    for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(p);
                    }
                }
                FavoritesManager.getInstance().onDeleted(normTarget);
                return true;
            }
            boolean deleted = Files.deleteIfExists(normTarget);
            if (deleted) {
                FavoritesManager.getInstance().onDeleted(normTarget);
            }
            return deleted;
        } catch (IOException e) {
            ChatKeeperClient.LOGGER.error("Failed to delete {}", normTarget, e);
            return false;
        }
    }

    public enum CategoryHint {
        NONE,
        SINGLEPLAYER,
        MULTIPLAYER,
        CUSTOM
    }

    public enum OperationStatus {
        SUCCESS,
        INVALID_NAME,
        ALREADY_EXISTS,
        PROTECTED_OR_INVALID,
        IO_ERROR
    }

    public record OperationResult(OperationStatus status, @Nullable Path resultPath) {
        public boolean isSuccess() {
            return this.status == OperationStatus.SUCCESS;
        }
    }

    public static final class FolderNode {
        private final Path path;
        private final String name;
        private final int depth;
        private final boolean protectedFolder;
        private final List<FolderNode> subFolders;
        private final List<LogFileEntry> files;

        public FolderNode(
                Path path,
                String name,
                int depth,
                boolean protectedFolder,
                List<FolderNode> subFolders,
                List<LogFileEntry> files
        ) {
            this.path = path;
            this.name = name;
            this.depth = depth;
            this.protectedFolder = protectedFolder;
            this.subFolders = subFolders;
            this.files = files;
        }

        public Path path() {
            return this.path;
        }

        public String name() {
            return this.name;
        }

        public int depth() {
            return this.depth;
        }

        public boolean isProtected() {
            return this.protectedFolder;
        }

        public List<FolderNode> subFolders() {
            return this.subFolders;
        }

        public List<LogFileEntry> files() {
            return this.files;
        }

        public int countTotalFiles() {
            int total = this.files.size();
            for (FolderNode sub : this.subFolders) {
                total += sub.countTotalFiles();
            }
            return total;
        }

        private int sortPriority() {
            if (this.protectedFolder && "singleplayer".equalsIgnoreCase(this.name)) {
                return 0;
            }
            if (this.protectedFolder && "multiplayer".equalsIgnoreCase(this.name)) {
                return 1;
            }
            return 2;
        }
    }

    public static final class LogFileEntry {
        private final boolean singleplayer;
        private final CategoryHint categoryHint;
        private final String sourceName;
        private final String fileName;
        private final Path path;
        private final int depth;
        private final long lastModified;

        @Nullable
        private List<String> cachedLines;

        public LogFileEntry(
                boolean singleplayer,
                CategoryHint categoryHint,
                String sourceName,
                String fileName,
                Path path,
                int depth,
                long lastModified
        ) {
            this.singleplayer = singleplayer;
            this.categoryHint = categoryHint;
            this.sourceName = sourceName;
            this.fileName = fileName;
            this.path = path;
            this.depth = depth;
            this.lastModified = lastModified;
        }

        public boolean singleplayer() {
            return this.singleplayer;
        }

        public CategoryHint categoryHint() {
            return this.categoryHint;
        }

        public String sourceName() {
            return this.sourceName;
        }

        public String fileName() {
            return this.fileName;
        }

        public Path path() {
            return this.path;
        }

        public int depth() {
            return this.depth;
        }

        public long lastModified() {
            return this.lastModified;
        }

        public List<String> getLines() {
            if (this.cachedLines == null) {
                try {
                    this.cachedLines = List.copyOf(Files.readAllLines(this.path, StandardCharsets.UTF_8));
                } catch (IOException e) {
                    ChatKeeperClient.LOGGER.error("Failed to read log file {}", this.path, e);
                    this.cachedLines = List.of();
                }
            }
            return this.cachedLines;
        }

        public boolean containsText(String lowerQuery) {
            for (String line : this.getLines()) {
                if (line.toLowerCase(Locale.ROOT).contains(lowerQuery)) {
                    return true;
                }
            }
            return false;
        }
    }
}