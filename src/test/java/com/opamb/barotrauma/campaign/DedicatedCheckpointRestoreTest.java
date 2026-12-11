package com.opamb.barotrauma.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.DirectoryLock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

import static com.opamb.barotrauma.campaign.DedicatedCheckpointRestore.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;

class DedicatedCheckpointRestoreTest {
    @TempDir Path universe;

    @Test
    void switchesWholeSaveOnceAndKeepsConfigAndIronmanDeaths() throws IOException {
        Path world = fixture();
        Path working = CampaignCheckpoint.storage(world);
        UUID crew = UUID.randomUUID();
        CampaignCheckpoint.recordIronmanDeath(world, crew);
        Path pending = queue(world);

        assertEquals(RESTORED, DedicatedCheckpointRestore.beforeOpen(world, false));
        assertEquals(NONE, DedicatedCheckpointRestore.beforeOpen(world, false));
        assertEquals("snapshot crew", Files.readString(world.resolve("crew")));
        assertEquals("active config", Files.readString(world.resolve("serverconfig/test.toml")));
        assertEquals("failed crew", Files.readString(backup(working).resolve("crew")));
        assertTrue(CampaignCheckpoint.ironmanDeath(world, crew));
        assertFalse(Files.exists(pending));
    }

    @Test
    void duplicateRequestAndOpenWorldCannotReplaceOrConsumeQueue() throws IOException {
        Path world = fixture();
        Path first = queue(world);
        Path second = DedicatedCheckpointRestore.prepare(world);
        assertThrows(IOException.class, () -> DedicatedCheckpointRestore.queue(world, second));
        try (var lock = DirectoryLock.create(world)) {
            assertThrows(IOException.class, () -> DedicatedCheckpointRestore.beforeOpen(world, false));
        }
        assertTrue(Files.isDirectory(first));
        assertEquals("failed crew", Files.readString(world.resolve("crew")));
        assertEquals(RESTORED, DedicatedCheckpointRestore.beforeOpen(world, false));
    }

    @Test
    void corruptedAndMissingArchivesNeverCreateARequest() throws IOException {
        Path world = fixture();
        Path archive = CampaignCheckpoint.storage(world).resolve("checkpoint.zip");
        Files.writeString(archive, "invalid archive");
        assertThrows(IOException.class, () -> DedicatedCheckpointRestore.prepare(world));
        Files.delete(archive);
        assertThrows(IOException.class, () -> DedicatedCheckpointRestore.prepare(world));
        assertEquals(NONE, DedicatedCheckpointRestore.beforeOpen(world, false));
        assertEquals("failed crew", Files.readString(world.resolve("crew")));
    }

    @Test
    void validZipWithBrokenLevelDataCannotReplaceWorld() throws IOException {
        Path world = fixture();
        Files.writeString(world.resolve("level.dat"), "not Minecraft NBT");
        CampaignCheckpoint.capture(world);
        writeLevel(world);

        assertThrows(IOException.class, () -> DedicatedCheckpointRestore.prepare(world));
        assertEquals(NONE, DedicatedCheckpointRestore.beforeOpen(world, false));
        assertNotNull(NbtIo.readCompressed(world.resolve("level.dat").toFile()));
    }

    @Test
    void damagedStageKeepsOriginalAndConsumesRequest() throws IOException {
        Path world = fixture();
        Path pending = queue(world);
        Files.writeString(pending.resolve("world/crew"), "damaged after validation");

        assertEquals(ORIGINAL_RETAINED, DedicatedCheckpointRestore.beforeOpen(world, false));
        assertEquals("failed crew", Files.readString(world.resolve("crew")));
        assertEquals(NONE, DedicatedCheckpointRestore.beforeOpen(world, false));
    }

    @Test
    void worldIdentityChangeAndHardcoreBothAbortRestore() throws IOException {
        Path world = fixture();
        Path pending = queue(world);
        Path identity = world.resolve(".barotrauma-checkpoint-id");
        String original = Files.readString(identity);
        Files.writeString(identity, UUID.randomUUID().toString());
        assertEquals(ORIGINAL_RETAINED, DedicatedCheckpointRestore.beforeOpen(world, false));
        assertFalse(Files.exists(pending));
        assertEquals("failed crew", Files.readString(world.resolve("crew")));
        Files.writeString(identity, original);
        queue(world);
        assertEquals(ORIGINAL_RETAINED, DedicatedCheckpointRestore.beforeOpen(world, true));
        assertEquals("failed crew", Files.readString(world.resolve("crew")));
    }

    @Test
    void interruptedFirstMoveRecoversOriginalOnStartup() throws IOException {
        Path world = fixture();
        Path working = CampaignCheckpoint.storage(world);
        Path pending = queue(world);
        Path backup = working.resolve("before-reload-" + Files.readAllLines(pending.resolve("request")).get(1));
        Files.move(world, backup, StandardCopyOption.ATOMIC_MOVE);

        assertEquals(ORIGINAL_RETAINED, DedicatedCheckpointRestore.beforeOpen(world, false));
        assertEquals("failed crew", Files.readString(world.resolve("crew")));
        assertEquals(NONE, DedicatedCheckpointRestore.beforeOpen(world, false));
    }

    @Test
    void interruptedCleanupKeepsAlreadyRestoredCheckpoint() throws IOException {
        Path world = fixture();
        Path working = CampaignCheckpoint.storage(world);
        Path pending = queue(world);
        Path backup = working.resolve("before-reload-" + Files.readAllLines(pending.resolve("request")).get(1));
        CampaignCheckpoint.replaceWorld(world, pending.resolve("world"), backup);
        Files.writeString(world.resolve("crew"), "subsequent voyage");

        assertEquals(RESTORED, DedicatedCheckpointRestore.beforeOpen(world, false));
        assertEquals("subsequent voyage", Files.readString(world.resolve("crew")));
        assertEquals("failed crew", Files.readString(backup.resolve("crew")));
        assertEquals(NONE, DedicatedCheckpointRestore.beforeOpen(world, false));
    }

    private Path fixture() throws IOException {
        Path world = Files.createDirectory(universe.resolve("campaign"));
        writeLevel(world);
        Files.writeString(world.resolve("crew"), "snapshot crew");
        CampaignCheckpoint.capture(world);
        Files.writeString(world.resolve("crew"), "failed crew");
        Files.writeString(Files.createDirectory(world.resolve("serverconfig")).resolve("test.toml"), "active config");
        return world;
    }

    private static void writeLevel(Path world) throws IOException {
        var root = new CompoundTag();
        var data = new CompoundTag();
        data.put("WorldGenSettings", new CompoundTag());
        root.put("Data", data);
        NbtIo.writeCompressed(root, world.resolve("level.dat").toFile());
    }

    private static Path queue(Path world) throws IOException {
        DedicatedCheckpointRestore.queue(world, DedicatedCheckpointRestore.prepare(world));
        return CampaignCheckpoint.storageRoot(world).resolve("restore-pending");
    }

    private static Path backup(Path storage) throws IOException {
        try (var files = Files.list(storage)) {
            return files.filter(path -> path.getFileName().toString().startsWith("before-reload-")).findFirst()
                    .orElseThrow();
        }
    }
}
