package com.opamb.barotrauma.campaign;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class CampaignCheckpointTest {
    @TempDir Path saves;

    @Test
    void restoresTheWholeLastCheckpointAndKeepsThePreReloadWorld() throws IOException {
        Path world = Files.createDirectory(saves.resolve("campaign"));
        Path player = Files.createDirectories(world.resolve("playerdata")).resolve("crew.dat");
        Path ship = Files.createDirectories(world.resolve("dimensions/barotrauma/the_deep/data")).resolve("ship.dat");
        Files.writeString(world.resolve("level.dat"), "first station");
        Files.writeString(player, "alive");
        Files.writeString(ship, "first station");
        Files.writeString(world.resolve("session.lock"), "active lock");
        Path config = Files.createDirectories(world.resolve("serverconfig")).resolve("barotrauma-server.toml");
        Files.writeString(config, "mid-round");
        CampaignCheckpoint.capture(world);

        Files.writeString(world.resolve("level.dat"), "second station");
        Files.writeString(ship, "cargo unloaded");
        CampaignCheckpoint.capture(world);

        Files.writeString(player, "dead");
        Files.writeString(config, "ironman");
        Files.writeString(ship, "hull damaged");
        Files.writeString(world.resolve("during-failed-round"), "new data");
        Path staged = CampaignCheckpoint.prepareRestore(world);
        assertEquals("dead", Files.readString(player));
        assertFalse(Files.exists(staged.resolve("session.lock")));
        CampaignCheckpoint.installRestore(world, staged);

        assertEquals("second station", Files.readString(world.resolve("level.dat")));
        assertEquals("alive", Files.readString(player));
        assertEquals("ironman", Files.readString(config));
        assertEquals("cargo unloaded", Files.readString(ship));
        assertFalse(Files.exists(world.resolve("during-failed-round")));
        assertTrue(CampaignCheckpoint.available(world));
        assertEquals("dead", Files.readString(checkpointStorage(world).resolve("before-reload/playerdata/crew.dat")));
    }

    @Test
    void malformedCheckpointDoesNotTouchTheCurrentWorld() throws IOException {
        Path world = Files.createDirectory(saves.resolve("campaign"));
        Files.writeString(world.resolve("level.dat"), "current");
        CampaignCheckpoint.capture(world);

        Path archive = checkpointStorage(world).resolve("checkpoint.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("../outside-world"));
            zip.write(1);
        }

        assertThrows(IOException.class, () -> CampaignCheckpoint.prepareRestore(world));
        assertEquals("current", Files.readString(world.resolve("level.dat")));
        assertFalse(Files.exists(checkpointStorage(world).resolve("outside-world")));
        assertFalse(Files.exists(checkpointStorage(world).resolve("before-reload")));
    }

    @Test
    void unavailableSnapshotCannotBeLoadedFromAnotherWorld() throws IOException {
        Path world = Files.createDirectory(saves.resolve("campaign"));
        Files.writeString(world.resolve("level.dat"), "original world");
        CampaignCheckpoint.capture(world);
        Path renamed = saves.resolve("old");
        Files.move(world, renamed);

        Files.createDirectory(world);
        Files.writeString(world.resolve("level.dat"), "new world");
        assertFalse(CampaignCheckpoint.available(world));
        assertThrows(IOException.class, () -> CampaignCheckpoint.prepareRestore(world));
    }

    @Test
    void restoreRejectsAnOpenWorld() throws IOException {
        Path world = Files.createDirectory(saves.resolve("campaign"));
        Files.writeString(world.resolve("level.dat"), "before death");
        CampaignCheckpoint.capture(world);
        Path staged = CampaignCheckpoint.prepareRestore(world);
        Files.writeString(world.resolve("level.dat"), "live session");
        try (var lock = net.minecraft.util.DirectoryLock.create(world)) {
            assertThrows(IOException.class, () -> CampaignCheckpoint.installRestore(world, staged));
            assertEquals("live session", Files.readString(world.resolve("level.dat")));
            assertTrue(Files.exists(staged));
        }
    }

    @Test
    void ironmanDeathSurvivesRestoringAnOlderWorld() throws IOException {
        Path world = Files.createDirectory(saves.resolve("campaign"));
        Files.writeString(world.resolve("level.dat"), "before death");
        CampaignCheckpoint.capture(world);
        var player = java.util.UUID.randomUUID();
        CampaignCheckpoint.recordIronmanDeath(world, player);
        CampaignCheckpoint.installRestore(world, CampaignCheckpoint.prepareRestore(world));
        assertTrue(CampaignCheckpoint.ironmanDeath(world, player));
        assertFalse(CampaignCheckpoint.ironmanDeath(world, java.util.UUID.randomUUID()));
    }

    private Path checkpointStorage(Path world) throws IOException {
        return saves.resolve(".barotrauma-checkpoints").resolve(world.getFileName())
                .resolve(Files.readString(world.resolve(".barotrauma-checkpoint-id")));
    }
}
