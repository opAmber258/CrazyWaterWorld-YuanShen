package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.BarotraumaMod;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** A campaign save, independent of Minecraft's live autosave. */
public final class CampaignCheckpoint {
    private static final String LEVEL_DATA = "level.dat";
    private static final String SESSION_LOCK = "session.lock";
    private static final String SERVER_CONFIG = "serverconfig";
    private static final String WORLD_ID = ".barotrauma-checkpoint-id";

    private CampaignCheckpoint() {}

    static boolean enabled(MinecraftServer server) {
        return !server.isHardcore();
    }

    public static Path worldDirectory(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
    }

    public static boolean available(Path world) {
        try {
            return Files.isRegularFile(storage(world).resolve("checkpoint.zip"));
        } catch (IOException e) {
            return false;
        }
    }

    static void captureSavedWorld(MinecraftServer server) {
        if (!enabled(server)) return;
        try {
            capture(worldDirectory(server));
            BarotraumaMod.LOGGER.info("[campaign] Saved campaign checkpoint");
        } catch (IOException e) {
            BarotraumaMod.LOGGER.error("[campaign] Could not save campaign checkpoint", e);
        }
    }

    static Path storage(Path world) throws IOException {
        return storageRoot(world).resolve(identity(world).toString());
    }

    static Path storageRoot(Path world) {
        return world.getParent().resolve(".barotrauma-checkpoints").resolve(world.getFileName());
    }

    static UUID identity(Path world) throws IOException {
        try {
            return UUID.fromString(Files.readString(world.resolve(WORLD_ID)).strip());
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid campaign world ID", e);
        }
    }

    static boolean ironmanDeath(Path world, UUID player) throws IOException {
        return Files.isRegularFile(world.resolve(WORLD_ID))
                && Files.isRegularFile(storage(world).resolve("ironman").resolve(player.toString()));
    }

    static void recordIronmanDeath(Path world, UUID player) throws IOException {
        ensureIdentity(world);
        Path deaths = Files.createDirectories(storage(world).resolve("ironman"));
        Files.writeString(deaths.resolve(player.toString()), "", StandardOpenOption.CREATE);
    }

    private static void ensureIdentity(Path world) throws IOException {
        Path worldId = world.resolve(WORLD_ID);
        if (Files.notExists(worldId)) {
            Files.writeString(worldId, UUID.randomUUID().toString(), StandardOpenOption.CREATE_NEW);
        }
    }

    // The server has already flushed player, chunk, and ship data on the calling thread.
    static void capture(Path world) throws IOException {
        if (!Files.isRegularFile(world.resolve(LEVEL_DATA))) {
            throw new IOException("The world has no level.dat");
        }
        ensureIdentity(world);
        Path work = Files.createDirectories(storage(world));
        Path pending = Files.createTempFile(work, "checkpoint-", ".tmp");
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(pending))) {
                zip.setLevel(Deflater.BEST_SPEED);
                Files.walkFileTree(world, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                        return world.relativize(directory).equals(Path.of(SERVER_CONFIG))
                                ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                        Path relative = world.relativize(file);
                        if (relative.equals(Path.of(SESSION_LOCK))) return FileVisitResult.CONTINUE;
                        if (!attributes.isRegularFile()) {
                            throw new IOException("Unsupported world file: " + relative);
                        }
                        zip.putNextEntry(new ZipEntry(relative.toString().replace('\\', '/')));
                        Files.copy(file, zip);
                        zip.closeEntry();
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
            Files.move(pending, work.resolve("checkpoint.zip"), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    /** Extract and validate before disconnecting. The live world remains untouched if this fails. */
    public static Path prepareRestore(Path world) throws IOException {
        Path work = storage(world);
        Path staged = Files.createTempDirectory(work, "restore-");
        try (var zip = new ZipFile(work.resolve("checkpoint.zip").toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                Path file = staged.resolve(entry.getName()).normalize();
                if (!file.startsWith(staged) || file.equals(staged)
                        || file.equals(staged.resolve(SESSION_LOCK)) || entry.isDirectory()) {
                    throw new IOException("Invalid checkpoint entry: " + entry.getName());
                }
                Files.createDirectories(file.getParent());
                var crc = new CRC32();
                try (var input = new CheckedInputStream(zip.getInputStream(entry), crc)) {
                    if (Files.copy(input, file) != entry.getSize() || crc.getValue() != entry.getCrc()) {
                        throw new IOException("Damaged checkpoint entry: " + entry.getName());
                    }
                }
            }
            if (!Files.isRegularFile(staged.resolve(LEVEL_DATA))
                    || Files.mismatch(world.resolve(WORLD_ID), staged.resolve(WORLD_ID)) != -1) {
                throw new IOException("The checkpoint does not belong to this world");
            }
            return staged;
        } catch (IOException | RuntimeException e) {
            try {
                discardStage(staged);
            } catch (IOException cleanupFailure) {
                e.addSuppressed(cleanupFailure);
            }
            throw e;
        }
    }

    /** Call only after the server has closed the world and released its session lock. */
    public static void installRestore(Path world, Path staged) throws IOException {
        requireUnlocked(world);
        preserveServerConfig(world, staged);
        Path backup = storage(world).resolve("before-reload");
        discardStage(backup);
        moveRestoredWorld(world, staged, backup);
    }

    static void requireUnlocked(Path world) throws IOException {
        try {
            if (DirectoryLock.isLocked(world)) throw new IOException("The campaign world is still running");
        } catch (OverlappingFileLockException e) {
            throw new IOException("The campaign world is still running", e);
        }
    }

    static void replaceWorld(Path world, Path staged, Path backup) throws IOException {
        preserveServerConfig(world, staged);
        moveRestoredWorld(world, staged, backup);
    }

    private static void moveRestoredWorld(Path world, Path staged, Path backup) throws IOException {
        Files.move(world, backup, StandardCopyOption.ATOMIC_MOVE);
        try {
            Files.move(staged, world, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try {
                Files.move(backup, world, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException restoreFailure) {
                e.addSuppressed(restoreFailure);
            }
            throw e;
        }
    }

    // Forge keeps the host's settings inside the world directory. They outlive a campaign restore.
    private static void preserveServerConfig(Path world, Path staged) throws IOException {
        Path source = world.resolve(SERVER_CONFIG);
        Path destination = staged.resolve(SERVER_CONFIG);
        discardStage(destination);
        if (Files.notExists(source)) return;
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
                Files.createDirectories(destination.resolve(source.relativize(directory)));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                if (!attributes.isRegularFile()) throw new IOException("Unsupported server config file: " + file);
                Files.copy(file, destination.resolve(source.relativize(file)));
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public static void discardStage(Path directory) throws IOException {
        if (Files.notExists(directory)) return;
        try (var contents = Files.walk(directory)) {
            for (Path path : contents.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
