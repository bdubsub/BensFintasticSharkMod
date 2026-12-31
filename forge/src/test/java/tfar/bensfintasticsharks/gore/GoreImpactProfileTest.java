package tfar.bensfintasticsharks.gore;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoreImpactProfileTest {
    private static final GoreDebugSettings.Settings DEFAULTS =
            new GoreDebugSettings.Settings(14, 0.45F, 28, 0.85F, 240, 5, 0.48F, 120);

    @Test
    void sharkBiteBloodTrailLingersAtLeastTenSecondsByDefault() {
        GoreImpactProfile bite = GoreImpactProfile.forKind(GoreImpactKind.BITE, GoreDebugSettings.current());
        assertTrue(bite.woundLifetime() >= 200,
                "Shark bite blood trail must linger for at least 10 seconds (200 ticks), actual=" + bite.woundLifetime());
    }

    @Test
    void damageKindDistinguishesBitesThrashAndKills() {
        assertEquals(GoreImpactKind.BITE, GoreImpactKind.forDamage(false, false));
        assertEquals(GoreImpactKind.THRASH, GoreImpactKind.forDamage(false, true));
        assertEquals(GoreImpactKind.FATAL, GoreImpactKind.forDamage(true, true));
    }

    @Test
    void bloodIntensityIncreasesFromBiteThroughReleaseAndKill() {
        GoreImpactProfile bite = GoreImpactProfile.forKind(GoreImpactKind.BITE, DEFAULTS);
        GoreImpactProfile thrash = GoreImpactProfile.forKind(GoreImpactKind.THRASH, DEFAULTS);
        GoreImpactProfile release = GoreImpactProfile.forKind(GoreImpactKind.THRASH_RELEASE, DEFAULTS);
        GoreImpactProfile fatal = GoreImpactProfile.forKind(GoreImpactKind.FATAL, DEFAULTS);

        assertEquals(4, bite.particleCount());
        assertEquals(4, bite.mistCount());
        assertEquals(11, thrash.particleCount());
        assertEquals(28, release.particleCount());
        assertEquals(28, release.mistCount());
        assertEquals(42, fatal.particleCount());
        assertEquals(42, fatal.mistCount());
        assertEquals(112, fatal.particleLifetime());
        assertEquals(DEFAULTS.remainsCount(), fatal.remainsCount());
        assertEquals(0, release.remainsCount());
    }

    @Test
    void victimsScaleBloodSizeCountsAndSpreadByMobSize() {
        GoreImpactProfile base = GoreImpactProfile.forKind(GoreImpactKind.FATAL, DEFAULTS);
        GoreImpactProfile salmon = base.forTarget(0.7F, 0.4F);
        GoreImpactProfile player = base.forTarget(0.6F, 1.8F);
        GoreImpactProfile largeMob = base.forTarget(2.0F, 2.0F);
        GoreImpactProfile hugeMob = base.forTarget(3.5F, 2.0F);
        assertEquals(GoreImpactProfile.SizeTier.SMALL, GoreImpactProfile.sizeTierFor(0.7F, 0.4F));
        assertEquals(GoreImpactProfile.SizeTier.MEDIUM, GoreImpactProfile.sizeTierFor(0.6F, 1.8F));
        assertEquals(GoreImpactProfile.SizeTier.LARGE, GoreImpactProfile.sizeTierFor(2.0F, 2.0F));
        assertEquals(GoreImpactProfile.SizeTier.HUGE, GoreImpactProfile.sizeTierFor(3.5F, 2.0F));
        assertTrue(salmon.particleScale() < player.particleScale());
        assertTrue(player.particleScale() < largeMob.particleScale());
        assertTrue(salmon.particleCount() < player.particleCount());
        assertTrue(player.particleCount() < largeMob.particleCount());
        assertTrue(largeMob.particleCount() < hugeMob.particleCount());
        assertTrue(salmon.remainsCount() < player.remainsCount());
        assertTrue(player.remainsCount() < largeMob.remainsCount());
        assertTrue(salmon.mistSpreadRadius() < player.mistSpreadRadius());
        assertTrue(salmon.remainsScale() < player.remainsScale());
        assertEquals(base.particleLifetime(), salmon.particleLifetime());
        assertEquals(1.0D, GoreImpactProfile.targetScale(Float.NaN, 1));
        assertEquals(1.0D, GoreImpactProfile.targetScale(0, 1));
        assertEquals(0.15D, GoreImpactProfile.targetScale(0.001F, 0.001F));
        assertEquals(3.0D, GoreImpactProfile.targetScale(Float.MAX_VALUE, Float.MAX_VALUE));
    }

    @Test
    void zeroParticlesAndMaximumDebugValuesStayBounded() {
        GoreDebugSettings.Settings disabled =
                new GoreDebugSettings.Settings(0, 4.0F, 1_200, 4.0F, 1_200, 32, 4.0F, 6_000);
        GoreImpactProfile noBlood = GoreImpactProfile.forKind(GoreImpactKind.FATAL, disabled);
        assertEquals(0, noBlood.particleCount());
        assertEquals(0, noBlood.mistCount());

        GoreDebugSettings.Settings maximum =
                new GoreDebugSettings.Settings(64, 4.0F, 1_200, 4.0F, 1_200, 32, 4.0F, 6_000);
        GoreImpactProfile maximumFatal = GoreImpactProfile.forKind(GoreImpactKind.FATAL, maximum);
        assertEquals(64, maximumFatal.particleCount());
        assertEquals(64, maximumFatal.mistCount());
        assertEquals(4.0F, maximumFatal.particleScale());
        assertEquals(1_200, maximumFatal.particleLifetime());
        assertEquals(32, maximumFatal.remainsCount());
    }
}
