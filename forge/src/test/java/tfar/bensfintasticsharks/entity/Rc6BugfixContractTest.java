package tfar.bensfintasticsharks.entity;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Rc6BugfixContractTest {

    private static Path projectRoot() {
        Path cwd = Path.of("").toAbsolutePath();
        if (Files.isDirectory(cwd.resolve("common")) && Files.isDirectory(cwd.resolve("forge"))) {
            return cwd;
        }
        return cwd.getParent();
    }

    @Test
    void clientGoreEffectsDoesNotClampBloodTrailsToThreeSeconds() throws IOException {
        String source = Files.readString(projectRoot().resolve(
                "forge/src/main/java/tfar/bensfintasticsharks/client/ClientGoreEffects.java"));
        assertFalse(source.contains("Math.min(60, profile.woundLifetime())"),
                "ClientGoreEffects must not clamp blood trail duration to 60 ticks (3 seconds)");
    }

    @Test
    void tigerSharkControllerUsesIdleClipWhenStationaryAndYieldsToThrashDuringGrab() throws IOException {
        String forgeSource = Files.readString(projectRoot().resolve(
                "forge/src/main/java/tfar/bensfintasticsharks/entity/TigerSharkEntityForge.java"));
        assertTrue(forgeSource.contains("isVisuallyMoving() ? SWIM : IDLE"),
                "TigerSharkEntityForge must gate SWIM vs IDLE on actual visual movement instead of swimming in place");
        assertTrue(forgeSource.contains("onBiteLanded("),
                "TigerSharkEntityForge must trigger prey grabs on bite impact");
        assertTrue(EntityAnimationPredicates.hasActiveGrab(10, true));
        assertFalse(EntityAnimationPredicates.hasActiveGrab(0, true));
        assertFalse(EntityAnimationPredicates.hasActiveGrab(10, false));
    }

    @Test
    void greenSeaTurtleCrawlDetectionHonorsClientPositionInterpolationOnLand() {
        assertTrue(EntityAnimationPredicates.isTurtleMovingForAnimation(false, 0.0D, 0.0004D),
                "Slow land crawl interpolated on client must activate crawl animation");
        assertFalse(EntityAnimationPredicates.isTurtleMovingForAnimation(false, 0.0D, 0.0D),
                "Stationary turtle on land must stay in crawl_idle");
        assertTrue(EntityAnimationPredicates.isTurtleMovingForAnimation(true, 0.0012D, 0.0D));
        assertFalse(EntityAnimationPredicates.isTurtleMovingForAnimation(true, 0.0002D, 0.0002D));
    }

    @Test
    void orcaSurfaceBreachGateRejectsBeachedAndDryLandStates() {
        assertFalse(EntityAnimationPredicates.canOrcaTriggerSurfaceBreach(false, true, 64, 64),
                "Beached grounded orca must never trigger a surface breach");
        assertFalse(EntityAnimationPredicates.canOrcaTriggerSurfaceBreach(false, false, 65, 64),
                "Dry airborne/landed orca out of water must not start a new breach");
        assertFalse(EntityAnimationPredicates.canOrcaTriggerSurfaceBreach(true, true, 63, 64),
                "Grounded shallow-water orca must not fire breach launch");
        assertTrue(EntityAnimationPredicates.canOrcaTriggerSurfaceBreach(true, false, 63, 64),
                "Submerged orca reaching the water surface normally triggers breach");
    }
}
