package tfar.bensfintasticsharks.gore;

/** Resolves the session tuning into the amount and spread for one hit event. */
public record GoreImpactProfile(int particleCount, float particleScale, int particleLifetime,
                                float woundScale, int woundLifetime, int remainsCount,
                                float remainsScale, int remainsLifetime, int mistCount,
                                double mistSpreadRadius, double mistSpeed) {
    private static final int MAX_PARTICLES = 64;
    private static final int MAX_PARTICLE_LIFETIME = 1_200;

    public static GoreImpactProfile forKind(GoreImpactKind kind, GoreDebugSettings.Settings tuning) {
        return switch (kind) {
            case BITE -> resolve(tuning, 0.25D, 0.65D, 0.75D,
                    0.25D, 0.08D, 0.025D, 0.8D, 1.0D, false);
            case THRASH -> resolve(tuning, 0.75D, 1.0D, 1.25D,
                    0.75D, 0.35D, 0.04D, 1.0D, 1.15D, false);
            case THRASH_RELEASE -> resolve(tuning, 2.0D, 1.25D, 2.0D,
                    2.0D, 0.7D, 0.07D, 1.35D, 1.25D, false);
            case FATAL -> resolve(tuning, 3.0D, 1.35D, 4.0D,
                    3.0D, 1.0D, 0.11D, 1.0D, 1.0D, true);
        };
    }

    public enum SizeTier {
        SMALL(0.30D, 0.25D, 0.50D, 0.50D),
        MEDIUM(0.70D, 0.65D, 0.85D, 0.85D),
        LARGE(1.00D, 1.00D, 1.10D, 1.10D),
        HUGE(1.35D, 1.35D, 1.35D, 1.35D);

        public final double countMultiplier;
        public final double remainsCountMultiplier;
        public final double scaleMultiplier;
        public final double spreadMultiplier;

        SizeTier(double countMultiplier, double remainsCountMultiplier,
                 double scaleMultiplier, double spreadMultiplier) {
            this.countMultiplier = countMultiplier;
            this.remainsCountMultiplier = remainsCountMultiplier;
            this.scaleMultiplier = scaleMultiplier;
            this.spreadMultiplier = spreadMultiplier;
        }
    }

    public static SizeTier sizeTierFor(float width, float height) {
        if (!Float.isFinite(width) || !Float.isFinite(height) || width <= 0 || height <= 0) {
            return SizeTier.MEDIUM;
        }
        double volume = width * (double) width * height;
        if (volume < 0.45D) return SizeTier.SMALL;
        if (volume < 2.5D) return SizeTier.MEDIUM;
        if (volume < 12.0D) return SizeTier.LARGE;
        return SizeTier.HUGE;
    }

    public GoreImpactProfile forTarget(float width, float height) {
        double size = targetScale(width, height);
        SizeTier tier = sizeTierFor(width, height);
        int scaledParticles = scaledCount(particleCount, tier.countMultiplier, MAX_PARTICLES);
        int scaledRemains = scaledCount(remainsCount, tier.remainsCountMultiplier, MAX_PARTICLES);
        int scaledMist = scaledCount(mistCount, tier.countMultiplier, MAX_PARTICLES);
        double effectiveScale = size * tier.scaleMultiplier;
        double effectiveSpread = size * tier.spreadMultiplier;
        return new GoreImpactProfile(
                scaledParticles,
                (float) (particleScale * effectiveScale),
                particleLifetime,
                (float) (woundScale * effectiveScale),
                woundLifetime,
                scaledRemains,
                (float) (remainsScale * effectiveScale),
                remainsLifetime,
                scaledMist,
                mistSpreadRadius * effectiveSpread,
                mistSpeed * Math.sqrt(effectiveSpread));
    }

    public static double targetScale(float width, float height) {
        if (!Float.isFinite(width) || !Float.isFinite(height) || width <= 0 || height <= 0) return 1.0D;
        return Math.max(0.15D, Math.min(3.0D, Math.cbrt(width * (double) width * height / (0.6D * 0.6D * 1.8D))));
    }

    private static GoreImpactProfile resolve(GoreDebugSettings.Settings tuning,
                                             double particleCountMultiplier, double scaleMultiplier,
                                             double lifetimeMultiplier, double mistCountMultiplier,
                                             double mistSpreadRadius, double mistSpeed,
                                             double woundScaleMultiplier, double woundLifetimeMultiplier,
                                             boolean fatal) {
        return new GoreImpactProfile(
                scaledCount(tuning.particleCount(), particleCountMultiplier, MAX_PARTICLES),
                scaledScale(tuning.particleScale(), scaleMultiplier),
                scaledLifetime(tuning.particleLifetime(), lifetimeMultiplier),
                scaledScale(tuning.woundScale(), woundScaleMultiplier),
                scaledLifetime(tuning.woundLifetime(), woundLifetimeMultiplier),
                fatal ? tuning.remainsCount() : 0,
                tuning.remainsScale(),
                tuning.remainsLifetime(),
                scaledCount(tuning.particleCount(), mistCountMultiplier, MAX_PARTICLES),
                mistSpreadRadius,
                mistSpeed);
    }

    private static int scaledCount(int count, double multiplier, int maximum) {
        if (count == 0) return 0;
        return Math.min(maximum, Math.max(1, (int) Math.ceil(count * multiplier)));
    }

    private static float scaledScale(float scale, double multiplier) {
        return (float) Math.min(4.0D, Math.max(0.1D, scale * multiplier));
    }

    private static int scaledLifetime(int lifetime, double multiplier) {
        return Math.min(MAX_PARTICLE_LIFETIME, Math.max(1, (int) Math.ceil(lifetime * multiplier)));
    }
}
