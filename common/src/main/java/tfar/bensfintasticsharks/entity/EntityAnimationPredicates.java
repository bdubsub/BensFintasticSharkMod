package tfar.bensfintasticsharks.entity;

/**
 * Pure animation and state-gate predicates kept free of Minecraft Entity class hierarchy
 * so both Forge controllers and fast non-bootstrapped JUnit tests share identical rules.
 */
public final class EntityAnimationPredicates {

    private EntityAnimationPredicates() {
    }

    public static boolean hasActiveGrab(int grabTimer, boolean hasLivingPassenger) {
        return grabTimer > 0 && hasLivingPassenger;
    }

    public static boolean isTurtleMovingForAnimation(boolean inWater, double velocityHorizSqr, double positionHorizSqr) {
        double effective = Math.max(velocityHorizSqr, positionHorizSqr);
        return effective > (inWater ? 0.0008D : 0.00015D);
    }

    public static boolean canOrcaTriggerSurfaceBreach(boolean inWater, boolean onGround, int blockY, int surfaceY) {
        return inWater && !onGround && blockY >= surfaceY - 1;
    }
}
