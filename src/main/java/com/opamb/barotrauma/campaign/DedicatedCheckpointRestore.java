package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.BarotraumaMod;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/** Publishes the prepared world only after validation, and installs it before the next server opens the save. */
public final class DedicatedCheckpointRestore {
    public enum Outcome { NONE, RESTORED, ORIGINAL_RETAINED }

    private static final String REQUEST = "request";
    private static final String STAGED = "world";

    private DedicatedCheckpointRestore() {}

    static Path prepare(Path world) throws IOException {
        UUID identity = CampaignCheckpoint.identity(world);
        Path prepared = Files.createTempDirectory(CampaignCheckpoint.storageRoot(world), "prepare-");
        try {
            Path staged = CampaignCheckpoint.prepareRestore(world);
            try {
                Files.move(staged, prepared.resolve(STAGED), StandardCopyOption.ATOMIC_MOVE);
            } finally {
                CampaignCheckpoint.discardStage(staged);
            }
            Path candidate = prepared.resolve(STAGED);
            var level = NbtIo.readCompressed(candidate.resolve("level.dat").toFile());
            if (!level.contains("Data", Tag.TAG_COMPOUND)
                    || !level.getCompound("Data").contains("WorldGenSettings", Tag.TAG_COMPOUND)) {
                throw new IOException("The checkpoint does not contain usable Minecraft level data");
            }
            Files.writeString(prepared.resolve(REQUEST), identity + "\n" + UUID.randomUUID() + "\n" + fingerprint(candidate));
            return prepared;
        } catch (IOException | RuntimeException e) {
            discard(prepared);
            throw e;
        }
    }

    static void queue(Path world, Path prepared) throws IOException {
        Path pending = pending(world);
        if (Files.exists(pending, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("A campaign restore is already queued");
        }
        Files.move(prepared, pending, StandardCopyOption.ATOMIC_MOVE);
    }

    private static Path pending(Path world) {
        return CampaignCheckpoint.storageRoot(world).resolve("restore-pending");
    }

    /** Called by the dedicated launcher before Minecraft can create or lock the save directory. */
    public static Outcome beforeOpen(Path world, boolean hardcore) throws IOException {
        Path pending = pending(world);
        if (!Files.exists(pending, LinkOption.NOFOLLOW_LINKS)) return Outcome.NONE;
        // Two concurrent starts must never reconcile or install the same request at the same time.
        try (var channel = FileChannel.open(pending.resolveSibling("restore.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.lock()) {
            if (!Files.exists(pending, LinkOption.NOFOLLOW_LINKS)) return Outcome.NONE;
            if (Files.exists(world, LinkOption.NOFOLLOW_LINKS)) CampaignCheckpoint.requireUnlocked(world);
            return installQueued(world, pending, hardcore);
        }
    }

    private static Outcome installQueued(Path world, Path pending, boolean hardcore) throws IOException {
        Path staged = pending.resolve(STAGED);
        Path backup = null;
        Outcome outcome;
        try {
            var request = Files.readAllLines(pending.resolve(REQUEST));
            if (request.size() != 3 || !request.get(2).matches("[0-9a-f]{64}")) {
                throw new IOException("Invalid campaign restore request");
            }
            UUID identity = UUID.fromString(request.get(0));
            UUID requestId = UUID.fromString(request.get(1));
            backup = CampaignCheckpoint.storageRoot(world).resolve(identity.toString())
                    .resolve("before-reload-" + requestId);
            if (!Files.exists(world, LinkOption.NOFOLLOW_LINKS)) {
                // The previous process stopped between the two directory moves. Recover the original first.
                Files.move(backup, world, StandardCopyOption.ATOMIC_MOVE);
                throw new IOException("Restore interrupted during world replacement");
            }
            if (!identity.equals(CampaignCheckpoint.identity(world))) {
                throw new IOException("The queued restore belongs to a different campaign world");
            }
            if (Files.isDirectory(backup) && Files.notExists(staged, LinkOption.NOFOLLOW_LINKS)) {
                // The staged world already became live, but the prior process had not consumed its request.
                outcome = Outcome.RESTORED;
            } else {
                if (hardcore) throw new IOException("Checkpoint restoration is disabled in hardcore mode");
                if (!identity.equals(CampaignCheckpoint.identity(staged))
                        || !request.get(2).equals(fingerprint(staged))) {
                    throw new IOException("The prepared campaign checkpoint is damaged or has changed");
                }
                CampaignCheckpoint.replaceWorld(world, staged, backup);
                outcome = Outcome.RESTORED;
            }
        } catch (IOException | RuntimeException e) {
            if (!Files.isDirectory(world, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Cannot open the campaign world. Recovery data remains at " + pending
                        + (backup == null ? "" : "; original backup: " + backup), e);
            }
            BarotraumaMod.LOGGER.error("[campaign] Checkpoint restore aborted, original world will open: {}", world, e);
            outcome = Outcome.ORIGINAL_RETAINED;
        }

        // Consume the request atomically before deleting its contents. A partial cleanup is never replayed.
        Path resolved = pending.resolveSibling("resolved-" + UUID.randomUUID());
        Files.move(pending, resolved, StandardCopyOption.ATOMIC_MOVE);
        discard(resolved);
        if (outcome == Outcome.RESTORED) {
            BarotraumaMod.LOGGER.info("[campaign] Restored checkpoint for {}; pre-restore world: {}", world, backup);
        }
        return outcome;
    }

    static void discard(Path directory) {
        try {
            CampaignCheckpoint.discardStage(directory);
        } catch (IOException e) {
            BarotraumaMod.LOGGER.warn("[campaign] Could not remove temporary restore directory {}", directory, e);
        }
    }

    private static String fingerprint(Path directory) throws IOException {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            try (var output = new DigestOutputStream(OutputStream.nullOutputStream(), digest);
                 var contents = Files.walk(directory)) {
                List<Path> files = contents.sorted().toList();
                for (Path path : files) {
                    if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) continue;
                    if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                        throw new IOException("Unsupported file in prepared checkpoint: " + path);
                    }
                    var name = directory.relativize(path).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    output.write(name);
                    output.write(0);
                    output.write(Long.toString(Files.size(path)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    output.write(0);
                    Files.copy(path, output);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
