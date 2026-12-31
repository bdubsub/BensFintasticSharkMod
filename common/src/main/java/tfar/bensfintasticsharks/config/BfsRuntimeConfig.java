package tfar.bensfintasticsharks.config;

/**
 * Common-module runtime bridge for server/common gameplay config values populated by Forge's
 * {@code BfsConfig}. Safe to read on both client and dedicated server with sensible defaults.
 */
public final class BfsRuntimeConfig {

    private static volatile boolean toothSheddingEnabled = true;
    private static volatile float toothSheddingChance = 0.20F;
    private static volatile int toothSheddingCooldownTicks = 1200;
    private static volatile int toothSheddingMaxDepth = 16;

    private static volatile boolean zippyThunderSoundEnabled = true;
    private static volatile float zippyThunderVolume = 1.2F;

    private static volatile boolean sharkBleedEnabled = true;
    private static volatile int sharkBleedDurationTicks = 240;
    private static volatile int sharkBleedIntervalTicks = 40;
    private static volatile float sharkBleedDamage = 1.0F;

    private BfsRuntimeConfig() {
    }

    public static boolean toothSheddingEnabled() {
        return toothSheddingEnabled;
    }

    public static float toothSheddingChance() {
        return toothSheddingChance;
    }

    public static int toothSheddingCooldownTicks() {
        return toothSheddingCooldownTicks;
    }

    public static int toothSheddingMaxDepth() {
        return toothSheddingMaxDepth;
    }

    public static boolean zippyThunderSoundEnabled() {
        return zippyThunderSoundEnabled;
    }

    public static float zippyThunderVolume() {
        return zippyThunderVolume;
    }

    public static void updateToothShedding(boolean enabled, double chance, int cooldownTicks, int maxDepth) {
        toothSheddingEnabled = enabled;
        toothSheddingChance = (float) Math.max(0.0D, Math.min(1.0D, chance));
        toothSheddingCooldownTicks = Math.max(20, cooldownTicks);
        toothSheddingMaxDepth = Math.max(1, Math.min(64, maxDepth));
    }

    public static void updateZippyThunder(boolean enabled, double volume) {
        zippyThunderSoundEnabled = enabled;
        zippyThunderVolume = (float) Math.max(0.0D, Math.min(4.0D, volume));
    }

    public static boolean sharkBleedEnabled() {
        return sharkBleedEnabled;
    }

    public static int sharkBleedDurationTicks() {
        return sharkBleedDurationTicks;
    }

    public static int sharkBleedIntervalTicks() {
        return sharkBleedIntervalTicks;
    }

    public static float sharkBleedDamage() {
        return sharkBleedDamage;
    }

    public static void updateSharkBleed(boolean enabled, int durationTicks, int intervalTicks, double damage) {
        sharkBleedEnabled = enabled;
        sharkBleedDurationTicks = Math.max(20, Math.min(1200, durationTicks));
        sharkBleedIntervalTicks = Math.max(10, Math.min(200, intervalTicks));
        sharkBleedDamage = (float) Math.max(0.1D, Math.min(20.0D, damage));
    }
}
