package be.cookies.studio.core.service;

import static org.junit.jupiter.api.Assertions.*;

import be.cookies.studio.core.model.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;

class LocalPackIntegrationTest {
    @TempDir Path temp;

    @Test
    @EnabledIfEnvironmentVariable(named = "COOKIECORE_FIXTURE_ZIP", matches = ".+")
    void installInspectUpdateAndRestoreLocalForgeFixture() throws Exception {
        Path zip = Path.of(System.getenv("COOKIECORE_FIXTURE_ZIP"));
        String hash = InstanceFiles.hash(zip);
        var initial =
                new OfficialInstance(
                        77,
                        "1.20.1",
                        "fixture-1",
                        ModLoader.FORGE,
                        "47.4.28",
                        "Fixture Forge",
                        "",
                        "https://example.org/fixture.zip",
                        hash);
        var next =
                new OfficialInstance(
                        77,
                        "1.20.1",
                        "fixture-2",
                        ModLoader.FORGE,
                        "47.4.28",
                        "Fixture Forge",
                        "",
                        "https://example.org/fixture.zip",
                        hash);
        var manager = new InstanceManager(temp, () -> {});
        new PrismLauncherService(temp).installModpack(initial, zip);
        var local = manager.list().getFirst();
        assertEquals(InstanceManager.State.UPDATE_AVAILABLE, manager.status(local, next).state());
        var service = new InstanceContentService(manager);
        var mods = service.list(local.id(), InstanceContentService.Kind.MODS);
        assertEquals(65, mods.size());
        var game = PrismLauncherService.gameDirectory(local.folder());
        var saves = Files.createDirectories(game.resolve("saves/Fixture"));
        Files.writeString(saves.resolve("level.dat"), "save");
        InstanceLaunch.update(manager, local.id(), next, zip, InstanceFiles.QUIET);
        assertEquals("save", Files.readString(saves.resolve("level.dat")));
        assertEquals(
                InstanceManager.State.INSTALLED,
                manager.status(manager.get(local.id()), next).state());
        manager.uninstall(local.id(), true, InstanceFiles.QUIET);
        assertTrue(manager.list().isEmpty());
        manager.restore(
                manager.operations().stream()
                        .filter(j -> j.kind().equals("UNINSTALL"))
                        .findFirst()
                        .orElseThrow()
                        .operation());
        assertEquals("save", Files.readString(saves.resolve("level.dat")));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "COOKIECORE_IMAGE_SMOKE", matches = "true")
    void livePrismMetadataSupportsFiveProfiles() throws Exception {
        var versions = new PrismVersions();
        String mc = "1.20.1";
        assertTrue(versions.minecraft().contains(mc));
        for (var loader : ModLoader.values()) {
            String version = loader == ModLoader.NEOFORGE ? "1.21.1" : mc;
            var choices = versions.loaders(version, loader);
            assertFalse(choices.isEmpty(), loader.name());
            var manager = new InstanceManager(temp, () -> {}, versions);
            var profile =
                    manager.create(
                            loader.name(),
                            version,
                            loader,
                            choices.getFirst(),
                            InstanceFiles.QUIET);
            assertEquals(loader, PrismArchive.describe(profile.folder()).loader());
        }
    }
}
