package tfar.bensfintasticsharks.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Shared destination steering and explicitly owned propulsion for fish and sharks. */
public class PitchSwimmingMoveControl extends MoveControl {

    private final float waterSpeedMultiplier;
    private final boolean easeSpeed;
    private final float upwardLimit;
    private final float downwardLimit;
    private final double verticalSpeedRatio;
    private AquaticRoute route;
    private Vec3 requestedGoal;
    private Vec3 progressWaypoint;
    private double bestWaypointDistance;
    private int stalledTicks;
    private boolean navigationOwned;
    private float pitchRate;
    private double routeSpeedCap = Double.POSITIVE_INFINITY;
    private Vec3 poweredCarry = Vec3.ZERO;
    private String routeState = "idle";
    private long routeAttempt;
    private Vec3 selectedWaypoint;
    private float targetPitch;
    private boolean directVerticalTarget;
    private Vec3 blockedGoal;
    private int retryAfterTick;
    private AquaticDepthGuidance.Step depthGuidance;
    private boolean settling;
    private boolean committedHeading;
    private float committedYaw;
    private boolean headingCorrectionUsed;
    private boolean waitingForHeading;
    private boolean longDirectVerticalRoute;
    private int headingHoldTicks;
    private double remainingVerticalDistance;
    private boolean routeStartedWithOpposingPitch;
    private boolean suppressSettlingTranslation;
    private boolean routeHandoff;
    private long tiltRevision = -1;
    private boolean tiltWasConfigured;

    @Override
    public boolean hasWanted() {
        return super.hasWanted() || settling || headingHoldTicks > 0;
    }

    @Override
    public void setWantedPosition(double x, double y, double z, double speed) {
        boolean navigationStillOwnsDestination = mob.getNavigation() instanceof PitchSwimmingNavigation pitchNavigation
                && pitchNavigation.requestedDestination() != null;
        if (navigationOwned && mob.getNavigation().getPath() == null && !navigationStillOwnsDestination) {
            navigationOwned = false;
            requestedGoal = null;
            route = null;
        }
        super.setWantedPosition(x, y, z, speed);
    }

    protected PitchSwimmingMoveControl(Mob mob, float waterSpeedMultiplier, boolean easeSpeed,
                                        float upwardLimit, float downwardLimit, double verticalSpeedRatio) {
        super(mob);
        this.waterSpeedMultiplier = waterSpeedMultiplier;
        this.easeSpeed = easeSpeed;
        this.upwardLimit = Math.abs(upwardLimit);
        this.downwardLimit = Math.abs(downwardLimit);
        this.verticalSpeedRatio = verticalSpeedRatio;
    }

    public String routeState() {
        return routeState;
    }

    public Snapshot snapshot() {
        double verticalReferenceSpeed = Math.abs(mob.getSpeed());
        boolean profiledMovement = SpeciesSettingsService.hasMovementProfile(mob);
        double verticalCeiling = profiledMovement ? configuredVerticalSpeedPerTick()
                : verticalReferenceSpeed * verticalSpeedRatio;
        double effectiveRatio = profiledMovement && verticalReferenceSpeed > 1.0e-8
                ? verticalCeiling / verticalReferenceSpeed : verticalSpeedRatio;
        return new Snapshot(routeAttempt, routeState, requestedGoal, selectedWaypoint, targetPitch,
                requestedGoal == null ? 0 : mob.position().distanceTo(requestedGoal), stalledTicks,
                poweredCarry, mob.getDeltaMovement().subtract(poweredCarry), effectiveRatio,
                verticalReferenceSpeed, verticalCeiling, settling,
                pitchRate, routeSpeedCap, depthGuidance == null ? 0 : depthGuidance.curvature(),
                longDirectVerticalRoute, waitingForHeading, mob.getYRot(), committedYaw);
    }

    public record Snapshot(long attempt, String state, Vec3 destination, Vec3 waypoint, float desiredPitch,
                           double remainingDistance, int stalledTicks, Vec3 poweredVelocity, Vec3 externalVelocity,
                           double verticalSpeedRatio, double verticalReferenceSpeed, double verticalSpeedCeiling,
                           boolean settling, float pitchRate, double routeSpeedCap, double depthCurvature,
                           boolean longDirectVerticalRoute, boolean waitingForHeading,
                           float currentYaw, float desiredYaw) {}

    /** Resets transient route and carry state for the server side movement fixture. */
    public void resetFixtureState() {
        operation = Operation.WAIT;
        route = null;
        requestedGoal = null;
        progressWaypoint = null;
        bestWaypointDistance = 0;
        stalledTicks = 0;
        navigationOwned = false;
        pitchRate = 0;
        routeSpeedCap = Double.POSITIVE_INFINITY;
        poweredCarry = Vec3.ZERO;
        routeState = "idle";
        selectedWaypoint = null;
        targetPitch = mob.getXRot();
        directVerticalTarget = false;
        blockedGoal = null;
        retryAfterTick = 0;
        depthGuidance = null;
        settling = false;
        committedHeading = false;
        committedYaw = mob.getYRot();
        headingCorrectionUsed = false;
        waitingForHeading = false;
        longDirectVerticalRoute = false;
        headingHoldTicks = 0;
        remainingVerticalDistance = 0;
        routeStartedWithOpposingPitch = false;
        suppressSettlingTranslation = false;
        routeHandoff = false;
    }

    /** Clears one navigation-owned destination without touching external velocity. */
    public void clearNavigationRequest() {
        operation = Operation.WAIT;
        route = null;
        requestedGoal = null;
        progressWaypoint = null;
        bestWaypointDistance = 0;
        stalledTicks = 0;
        navigationOwned = false;
        pitchRate = 0;
        routeSpeedCap = 0;
        selectedWaypoint = null;
        targetPitch = mob.getXRot();
        directVerticalTarget = false;
        blockedGoal = null;
        retryAfterTick = 0;
        depthGuidance = null;
        settling = false;
        committedHeading = false;
        headingCorrectionUsed = false;
        waitingForHeading = false;
        longDirectVerticalRoute = false;
        headingHoldTicks = 0;
        remainingVerticalDistance = 0;
        routeStartedWithOpposingPitch = false;
        suppressSettlingTranslation = false;
        routeHandoff = false;
        routeState = "idle";
        Vec3 observed = mob.getDeltaMovement();
        mob.setDeltaMovement(observed.subtract(poweredCarry));
        poweredCarry = Vec3.ZERO;
        mob.setXxa(0);
        mob.setYya(0);
        mob.setZza(0);
    }

    @Override
    public void tick() {
        if (MovementIntentOverrides.active(mob)) {
            mob.setSpeed((float) configuredHorizontalSpeedPerTick());
            return;
        }
        boolean tiltConfigured = SpeciesSettingsService.hasTiltProfile(mob);
        long revision = SpeciesSettingsService.revision();
        if (revision != tiltRevision && (tiltConfigured || tiltWasConfigured)) {
            route = null;
            requestedGoal = null;
        }
        tiltRevision = revision;
        tiltWasConfigured = tiltConfigured;
        if (!mob.isInWater()) {
            poweredCarry = Vec3.ZERO;
            stopInputs("idle");
            return;
        }
        if (headingHoldTicks > 0 && operation != Operation.MOVE_TO) headingHoldTicks--;
        if (operation != Operation.MOVE_TO) {
            prepareSettling();
            return;
        }
        var path = mob.getNavigation().getPath();
        Vec3 navigationDestination = mob.getNavigation() instanceof PitchSwimmingNavigation pitchNavigation
                ? pitchNavigation.requestedDestination() : null;
        // Navigation may finish its internal node path while the finite pitch route is still
        // swimming toward the captured destination. Only cancel when no custom route remains;
        // otherwise the pathfinder would restart the route and accumulate a horizontal orbit.
        if (navigationOwned && path == null && route == null && navigationDestination == null) {
            route = null;
            requestedGoal = null;
            navigationOwned = false;
            stopInputs("cancelled");
            return;
        }
        // Path#getTarget is the pathfinder's current node in this water navigation, not the
        // destination requested by the brain. A vertical path therefore exposed a different
        // depth node every tick and made the body repeatedly choose a new horizontal bearing.
        // Use the navigation target as the stable route destination and keep the path nodes
        // internal to navigation.
        BlockPos navigationTarget = path == null ? null : mob.getNavigation().getTargetPos();
        Vec3 goal = navigationDestination != null ? navigationDestination
                : navigationTarget == null ? new Vec3(wantedX, wantedY, wantedZ)
                : Vec3.atCenterOf(navigationTarget);
        if (mob instanceof AbstractSharkEntity<?>) goal = lowerToSwimmableDepth(goal);
        if (blockedGoal != null && blockedGoal.distanceToSqr(goal) < 1.0e-6
                && mob.tickCount < retryAfterTick) {
            stopInputs("blocked");
            return;
        }
        if (requestedGoal == null || requestedGoal.distanceToSqr(goal) > 1.0e-6) {
            routeHandoff = requestedGoal != null && "arrived".equals(routeState);
            requestedGoal = goal;
            suppressSettlingTranslation = false;
            longDirectVerticalRoute = goal.subtract(mob.position()).horizontalDistance()
                    <= Math.max(0.25D, mob.getBbWidth() * 0.2D)
                    && Math.abs(goal.y - mob.getY()) > 4.0D;
            routeAttempt++;
            navigationOwned = path != null;
            routeStartedWithOpposingPitch = isOpposingPitch(
                    AquaticMovement.forwardVector(mob.getYRot(), mob.getXRot()), goal.y - mob.getY());
            route = createRoute(goal);
            if (route == null && path == null && !clearSegment(mob.position(), goal)) {
                blockedGoal = goal;
                retryAfterTick = mob.tickCount + 20;
                requestedGoal = null;
                stopInputs("blocked");
                return;
            }
            progressWaypoint = null;
            stalledTicks = 0;
            committedHeading = false;
            headingCorrectionUsed = false;
            waitingForHeading = true;
        }
        if (route != null && route.arrived(mob.position())) {
            stopInputs("arrived");
            return;
        }

        boolean approachingBeforeTarget = route != null && route.isApproaching();
        // A missing custom route is still governed by the stable destination. Falling back to
        // wantedX/Y/Z here would reintroduce the pathfinder's transient node and undo the
        // destination capture above.
        Vec3 target = route == null ? goal : route.target(mob.position());
        boolean approachingAfterTarget = route != null && route.isApproaching();
        settling = false;
        selectedWaypoint = target;
        Vec3 delta = target.subtract(mob.position());
        remainingVerticalDistance = delta.y;
        double distance = delta.length();
        directVerticalTarget = delta.horizontalDistance() <= Math.max(0.25D, mob.getBbWidth() * 0.2D)
                && Math.abs(delta.y) > 0.35D;
        if (progressWaypoint == null || progressWaypoint.distanceToSqr(target) > 1.0e-6) {
            progressWaypoint = target;
            bestWaypointDistance = distance;
            stalledTicks = 0;
        }
        if (distance <= 0.35) {
            stopInputs(route == null ? "waypoint" : "arrived");
            return;
        }
        // A finite entry leg can carry the body a fraction past its destination before
        // the next server tick observes the arrival radius. Release the old heading as
        // soon as that crossing is detected so the swimmer makes one corrective turn
        // back to the endpoint instead of continuing a full horizontal orbit.
        boolean overshotWaypoint = route != null && route.isApproaching() && !headingCorrectionUsed
                && bestWaypointDistance < 2.0 && distance > bestWaypointDistance + 0.15;
        if (overshotWaypoint) {
            committedHeading = false;
            headingCorrectionUsed = true;
            bestWaypointDistance = distance;
            stalledTicks = 0;
        }
        routeState = route == null ? "path" : route.isApproaching() ? "clearance" : "approach";
        float targetSpeed = (float) configuredHorizontalSpeedPerTick();
        mob.setSpeed(easeSpeed ? Mth.lerp(0.125F, mob.getSpeed(), targetSpeed) : targetSpeed);
        // Near a vertical target, tiny horizontal residuals are numerical noise. Turning toward
        // each changing residual makes the body sweep left and right while it is climbing or
        // descending. Preserve the established bearing until a body-sized horizontal offset is
        // available for a meaningful turn.
        double horizontalHeadingThreshold = Math.max(0.1, mob.getBbWidth() * 0.5);
        boolean finalApproach = distance < 1.5D;
        float bearingYaw = directVerticalTarget ? mob.getYRot()
                : delta.horizontalDistance() > horizontalHeadingThreshold
                ? (float) Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90
                : overshotWaypoint && !finalApproach ? mob.getYRot() + 180.0F : mob.getYRot();
        boolean enteringDestinationLeg = approachingBeforeTarget && !approachingAfterTarget;
        if (enteringDestinationLeg) {
            headingCorrectionUsed = false;
            waitingForHeading = true;
        }
        if (!committedHeading || enteringDestinationLeg) {
            committedYaw = bearingYaw;
            committedHeading = true;
        }
        float desiredYaw = committedHeading ? committedYaw : mob.getYRot();
        mob.setYRot(rotlerp(mob.getYRot(), desiredYaw, AquaticMovement.MAX_YAW_STEP_DEGREES_PER_TICK));
        mob.yBodyRot = mob.getYRot();
        mob.yHeadRot = mob.getYRot();

        float routePitch = directVerticalTarget ? delta.y > 0.0D ? -90.0F : 90.0F
                : (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
        float desiredPitch = Mth.clamp(routePitch,
                -activePitchLimit(true, directVerticalTarget), activePitchLimit(false, directVerticalTarget));
        targetPitch = desiredPitch;
        depthGuidance = AquaticDepthGuidance.approach(delta.horizontalDistance(), delta.y, mob.getXRot());

        double yawError = Math.toRadians(Mth.wrapDegrees(desiredYaw - mob.getYRot()));
        double headingThrottle = Math.max(0.05, Math.cos(yawError));
        mob.setXxa(0);
        mob.setYya(0);
        double yawErrorDegrees = Math.abs(Mth.wrapDegrees(desiredYaw - mob.getYRot()));
        boolean holdForHeading = yawErrorDegrees > 90.0D
                || (routeHandoff && mob.getTarget() == null && yawErrorDegrees > 30.0D);
        mob.setZza(holdForHeading ? 0 : (float) headingThrottle);
        // Curvature is an angular steering demand, not a reason to stop the animal. The old
        // speed limit divided the pitch step by the whole cubic curve curvature, which reduced
        // a steep but valid route to a nearly stationary nose-up pose. Keep the existing curve
        // telemetry and pitch-rate ceiling, but retain enough scalar propulsion to make the
        // approved class vertical component attainable. The travel integrator applies the same
        // ceiling again to the actual body-forward vector.
        Vec3 routeForward = AquaticMovement.forwardVector(mob.getYRot(), mob.getXRot());
        boolean opposingPitch = routeStartedWithOpposingPitch && isOpposingPitch(routeForward)
                && (route == null || route.isApproaching() || !navigationOwned);
        // Keep scalar propulsion at cruise speed while an already pitched body reorients. The
        // established vertical floor remains in force for ordinary routes and final approach.
        double forwardTravelFloor = Math.min(Math.abs(mob.getSpeed())
                * (opposingPitch ? 1.0D : verticalSpeedRatio), configuredVerticalSpeedPerTick());
        routeSpeedCap = Math.min(distance * 0.1,
                Math.max(depthGuidance.speedLimit(), forwardTravelFloor));
        routeSpeedCap *= Math.max(0.25, headingThrottle);
        // Once the body is inside the final body sized approach, preserve the
        // configured travel class instead of letting the turn throttle reduce it
        // below the speed needed to finish the endpoint.
        if (distance < 1.5 && delta.horizontalDistance() > horizontalHeadingThreshold) {
            routeSpeedCap = Math.max(routeSpeedCap, Math.min(distance * 0.1, forwardTravelFloor));
        }
        boolean profiledMovement = SpeciesSettingsService.hasMovementProfile(mob);
        if (profiledMovement) {
            double requestedSpeed = configuredPoweredVelocity(routeForward, directVerticalTarget).length();
            routeSpeedCap = Math.min(distance, requestedSpeed) * Math.max(0.25, headingThrottle);
        }
        if (holdForHeading) routeSpeedCap = 0;
        boolean verticalTurnPending = tiltConfigured
                ? Math.abs(mob.getXRot() - targetPitch) > 5.0F
                : !profiledMovement || Math.abs(routeForward.y) < 0.95D;
        if (!profiledMovement && longDirectVerticalRoute && verticalTurnPending) {
            // Turn toward a true vertical destination before translating. Allowing the
            // horizontal component of the level pose to run for the full pitch transition
            // carries small fish out of bounded test volumes and makes a vertical climb look
            // like a sideways orbit.
            routeSpeedCap = Math.min(routeSpeedCap, 0.005D);
        }
        waitingForHeading = false;
        boolean blockedStep = route != null && routeSpeedCap > 1.0e-6
                && !clearSegment(mob.position(), mob.position().add(routeForward.scale(
                Math.min(routeSpeedCap, 0.1D))));

        if (distance < bestWaypointDistance - 1.0e-4) {
            bestWaypointDistance = distance;
            stalledTicks = 0;
        } else {
            stalledTicks += blockedStep ? 4 : 1;
            if (stalledTicks < 80) return;
            blockedGoal = requestedGoal;
            retryAfterTick = mob.tickCount + 400;
            mob.getNavigation().stop();
            mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            route = null;
            requestedGoal = null;
            navigationOwned = false;
            stopInputs("blocked");
        }
    }

    private AquaticRoute createRoute(Vec3 goal) {
        double radius = Math.max(0.35, Math.min(0.65, mob.getBbWidth() * 0.5));
        float limit = activePitchLimit(goal.y > mob.getY(), false);
        Vec3 approach = AquaticRoute.clearancePoint(mob.position(), goal, mob.getYRot(), limit,
                Math.max(1.0, mob.getBbWidth() * 2.0));
        if (approach != null) {
            if (clearSegment(mob.position(), approach) && clearSegment(approach, goal)) {
                return new AquaticRoute(goal, radius, approach);
            }
            Vec3 opposite = AquaticRoute.oppositeClearancePoint(mob.position(), goal, mob.getYRot(), limit,
                    Math.max(1.0, mob.getBbWidth() * 2.0));
            if (opposite != null && clearSegment(mob.position(), opposite) && clearSegment(opposite, goal)) {
                return new AquaticRoute(goal, radius, opposite);
            }
            return null;
        }
        // Keep a finite endpoint even when the conservative preview rejects the whole segment.
        // The travel step performs the same swept collision check for each actual movement
        // vector, while the route object prevents path navigation from abandoning a clearable
        // endpoint and accumulating a second horizontal orbit.
        double horizontal = goal.subtract(mob.position()).horizontalDistance();
        boolean directVertical = horizontal <= Math.max(0.25D, mob.getBbWidth() * 0.2D)
                && Math.abs(goal.y - mob.getY()) > 0.35D;
        if (!directVertical && !clearSegment(mob.position(), goal)) return null;
        return new AquaticRoute(goal, radius, null);
    }

    private static final double SHARK_SURFACE_CLEARANCE = 0.35D;

    private boolean clearSegment(Vec3 from, Vec3 to) {
        Vec3 displacement = to.subtract(from);
        int samples = (int) Math.ceil(displacement.length() * 2);
        if (samples > 96) return false;
        boolean sharkRising = mob instanceof AbstractSharkEntity<?> && displacement.y > 1.0e-4;
        for (int i = 0; i <= samples; i++) {
            Vec3 offset = displacement.scale(i / (double) Math.max(1, samples));
            AABB sample = bodyEnvelope(from.add(offset));
            if (!mob.level().noCollision(mob, sample) || !isFullySubmerged(sample)) {
                return false;
            }
            if (sharkRising && i > 0 && !hasSurfaceClearance(sample)) {
                return false;
            }
        }
        return true;
    }

    /** Conservative scaled body envelope used by both routing and recovery. */
    private AABB bodyEnvelope(Vec3 position) {
        AABB local = mob.getBoundingBox().move(position.subtract(mob.position())).deflate(0.01D);
        double horizontalMargin = Math.max(0.04D, mob.getBbWidth() * 0.08D);
        double verticalMargin = Math.max(0.04D, mob.getBbHeight() * 0.08D);
        AABB envelope = local.inflate(horizontalMargin, verticalMargin, horizontalMargin);
        // A shark can start from solid footing without its clearance margin reaching into the floor.
        return mob instanceof AbstractSharkEntity<?> ? envelope.setMinY(local.minY) : envelope;
    }

    private boolean isFullySubmerged(AABB envelope) {
        double[] xs = {envelope.minX, envelope.getCenter().x, envelope.maxX};
        double submergedTop = submergedTop(envelope);
        double[] ys = {envelope.minY, (envelope.minY + submergedTop) * 0.5D, submergedTop};
        double[] zs = {envelope.minZ, envelope.getCenter().z, envelope.maxZ};
        BlockPos.MutableBlockPos sample = new BlockPos.MutableBlockPos();
        for (double x : xs) {
            for (double y : ys) {
                for (double z : zs) {
                    if (!isBelowWater(sample.set(x, y, z), y)) return false;
                }
            }
        }
        return true;
    }

    private boolean hasSurfaceClearance(AABB envelope) {
        if (!isFullySubmerged(envelope)) return false;
        if (!(mob instanceof AbstractSharkEntity<?>)) return true;
        double clearanceTop = envelope.maxY + SHARK_SURFACE_CLEARANCE;
        double[] xs = {envelope.minX, envelope.getCenter().x, envelope.maxX};
        double[] zs = {envelope.minZ, envelope.getCenter().z, envelope.maxZ};
        BlockPos.MutableBlockPos sample = new BlockPos.MutableBlockPos();
        for (double x : xs) {
            for (double z : zs) {
                if (!isBelowWater(sample.set(x, clearanceTop, z), clearanceTop)) return false;
            }
        }
        return true;
    }

    private double submergedTop(AABB envelope) {
        return envelope.maxY;
    }

    private boolean isBelowWater(BlockPos pos, double y) {
        var fluid = mob.level().getFluidState(pos);
        return fluid.is(FluidTags.WATER) && y < pos.getY() + fluid.getHeight(mob.level(), pos);
    }

    private Vec3 lowerToSwimmableDepth(Vec3 position) {
        AABB envelope = bodyEnvelope(position);
        if (hasSurfaceClearance(envelope)) return position;

        BlockPos feet = BlockPos.containing(position);
        if (!mob.level().getFluidState(feet).is(FluidTags.WATER)
                && (!mob.level().getBlockState(feet).isAir()
                || !mob.level().getFluidState(feet.below()).is(FluidTags.WATER))) return position;

        // Prefer full surface clearance so sharks stay cleanly underwater and never breach.
        // In shallow water where terrain prevents the full margin, fall back to full submersion.
        int steps = (int) Math.ceil((mob.getBbHeight() + 1.5D) * 4.0D);
        Vec3 submergedFallback = null;
        for (int step = 1; step <= steps; step++) {
            double drop = step * 0.25D;
            AABB lowered = envelope.move(0, -drop, 0);
            if (!mob.level().noCollision(mob, lowered)) break;
            if (hasSurfaceClearance(lowered)) return position.add(0, -drop, 0);
            if (submergedFallback == null && isFullySubmerged(lowered)) {
                submergedFallback = position.add(0, -drop, 0);
            }
        }
        return submergedFallback != null ? submergedFallback : position;
    }

    private boolean recoverFromSurface() {
        if (!(mob instanceof AbstractSharkEntity<?>) || !mob.isInWater()) return false;
        AABB currentEnvelope = bodyEnvelope(mob.position());
        boolean breached = !isFullySubmerged(currentEnvelope);
        boolean tooCloseAndRising = !hasSurfaceClearance(currentEnvelope)
                && (mob.getXRot() < -2.0F || mob.getDeltaMovement().y > 0.005D || poweredCarry.y > 0.005D);
        if (!breached && !tooCloseAndRising) return false;

        Vec3 safe = lowerToSwimmableDepth(mob.position());
        double drop = mob.getY() - safe.y;
        if (drop <= 0.0D) return false;

        double step = Math.min(drop, 0.18D);
        if (!mob.level().noCollision(mob, mob.getBoundingBox().expandTowards(0, -step, 0))) return false;
        float recoveryPitch = Math.min(25.0F, activePitchLimit(false, false));
        float currentPitch = mob.getXRot();
        var next = SpeciesSettingsService.hasTiltProfile(mob)
                ? tunedPitchStep(currentPitch, pitchRate, recoveryPitch)
                : AquaticMovement.stepPitch(currentPitch, pitchRate, recoveryPitch);
        mob.setXRot(next.pitch());
        pitchRate = mob.getXRot() - currentPitch;
        mob.move(MoverType.SELF, new Vec3(0, -step, 0));
        mob.setDeltaMovement(Vec3.ZERO);
        poweredCarry = Vec3.ZERO;
        if (requestedGoal != null) {
            Vec3 clampedGoal = lowerToSwimmableDepth(requestedGoal);
            if (clampedGoal.y < requestedGoal.y - 1.0e-4) {
                requestedGoal = clampedGoal;
                route = createRoute(clampedGoal);
            }
        }
        routeState = "surface_recovery";
        return true;
    }

    Vec3 initialCruiseDestination() {
        Vec3 origin = mob.position();
        if (!isFullySubmerged(bodyEnvelope(origin))) return null;
        for (int turn = 0; turn < 8; turn++) {
            Vec3 ahead = AquaticMovement.forwardVector(mob.getYRot() + turn * 45, 0);
            Vec3 destination = origin.add(ahead.scale(4.0D));
            if (clearSegment(origin, destination)) return destination;
        }
        return null;
    }

    private void stopInputs(String state) {
        routeState = state;
        operation = Operation.WAIT;
        if (mob.getNavigation() instanceof PitchSwimmingNavigation pitchNavigation) {
            pitchNavigation.clearRequestedDestination();
        }
        mob.setXxa(0);
        mob.setYya(0);
        mob.setZza(0);
        Vec3 observed = mob.getDeltaMovement();
        mob.setDeltaMovement(observed.subtract(poweredCarry));
        poweredCarry = Vec3.ZERO;
        routeSpeedCap = 0;
        depthGuidance = null;
        remainingVerticalDistance = 0;
        headingHoldTicks = 24;
        suppressSettlingTranslation = "arrived".equals(state) && directVerticalTarget;
        prepareSettling();
    }

    private void prepareSettling() {
        boolean reserved = settling;
        settling = false;
        mob.setZza(0);
        routeSpeedCap = 0;
        if (Math.abs(mob.getXRot()) < 0.05 && Math.abs(pitchRate) < 0.015) return;
        if (mob.getSpeed() <= 0) {
            mob.setSpeed((float) mob.getAttributeValue(Attributes.MOVEMENT_SPEED) * waterSpeedMultiplier);
        }
        // Leveling is powered swimming, not a stationary pose correction. Keep the existing
        // species vertical travel class as the conservative floor for the final pose exit.
        double exitSpeed = configuredVerticalSpeedPerTick();
        if (!reserved) {
            // A full-speed level exit can be valid in open water but exceed a bounded fixture or
            // a real reef corridor. Reduce only as far as the swept clearance requires. This
            // keeps the exit translating without trading a safe pose for a wall collision.
            for (int attempt = 0; attempt < 8 && !clearExit(exitSpeed); attempt++) {
                exitSpeed *= 0.5;
            }
            if (exitSpeed <= 1.0e-4 || !clearExit(exitSpeed)) return;
        }
        settling = true;
        targetPitch = 0;
        routeSpeedCap = suppressSettlingTranslation ? 0 : exitSpeed;
        mob.setZza(suppressSettlingTranslation ? 0 : 1);
    }

    private boolean clearExit(double speed) {
        Vec3 position = mob.position();
        Vec3 checked = position;
        float pitch = mob.getXRot();
        float rate = pitchRate;
        for (int tick = 0; tick < 400; tick++) {
            var step = SpeciesSettingsService.hasTiltProfile(mob)
                    ? tunedPitchStep(pitch, rate, 0) : AquaticMovement.stepPitch(pitch, rate, 0);
            pitch = step.pitch();
            rate = step.rate();
            position = position.add(AquaticMovement.forwardVector(mob.getYRot(), pitch).scale(speed));
            boolean finished = Math.abs(pitch) < 0.05 && Math.abs(rate) < 0.015;
            if (tick % 8 == 7 || finished) {
                if (!clearSegment(checked, position)) return false;
                checked = position;
            }
            if (finished) return true;
        }
        return false;
    }

    /** External velocity is the change since the last owned carry, not an orthogonal guess. */
    public void travel(double acceleration, double friction, double horizontalCap, double speedFloor,
                        Vec3 input) {
        if (!MovementIntentOverrides.active(mob) && recoverFromSurface()) return;
        if (SpeciesSettingsService.hasMovementProfile(mob)) {
            travelConfigured(acceleration, friction, horizontalCap, speedFloor, input);
            return;
        }

        Vec3 delta = mob.getDeltaMovement();
        Vec3 external = new Vec3(externalComponent(delta.x, poweredCarry.x),
                externalComponent(delta.y, poweredCarry.y), externalComponent(delta.z, poweredCarry.z));
        // AI movement controls set zza before the entity travel callback, but a few vanilla water
        // paths can still deliver a zero travel vector on the first tick of a new route. If the
        // controller has a live destination, that zero would combine with an empty carry and
        // permanently bootstrap at rest while the nose continues pitching. Own the forward input
        // for that state so a wanted route always has a finite forward propulsion source.
        double propulsionInput = input.z;
        if (propulsionInput <= 0.0 && (operation == Operation.MOVE_TO
                || (settling && routeSpeedCap > 0))) {
            propulsionInput = 1.0;
        }
        double speed = Math.max(0, poweredCarry.length() + acceleration * Math.max(0, propulsionInput));
        if (propulsionInput > 0) speed = Math.max(speed, speedFloor);
        Vec3 forward = AquaticMovement.forwardVector(mob.getYRot(), mob.getXRot());
        boolean meaningfulVerticalError = Math.abs(remainingVerticalDistance) > 0.05;
        boolean opposingPitch = routeStartedWithOpposingPitch && isOpposingPitch(forward)
                && (route == null || route.isApproaching() || !navigationOwned);
        double speedCap = Math.min(horizontalCap / Math.max(1.0e-8, forward.horizontalDistance()), routeSpeedCap);
        if (Math.abs(forward.y) > 1.0e-8 && !opposingPitch) {
            speedCap = Math.min(speedCap,
                    configuredVerticalSpeedPerTick() / Math.abs(forward.y));
            if (meaningfulVerticalError) {
                boolean correctingVerticalDirection = remainingVerticalDistance * forward.y < -1.0e-6;
                if (correctingVerticalDirection) {
                    double levelingCap = configuredVerticalSpeedPerTick()
                            * (route == null || route.isApproaching() ? 1.0 : 0.125);
                    speedCap = Math.min(speedCap, Math.max(0.01, levelingCap));
                } else {
                    speedCap = Math.min(speedCap, Math.abs(remainingVerticalDistance) / Math.abs(forward.y));
                }
            }
        }
        if (propulsionInput > 0) speed = Math.min(speed, speedCap);
        if ((propulsionInput > 0 || settling) && (depthGuidance != null || settling)) {
            boolean correctingVerticalDirection = meaningfulVerticalError
                    && forward.y * remainingVerticalDistance < -1.0e-6;
            float desiredRate = settling
                    ? AquaticMovement.stepPitch(mob.getXRot(), pitchRate, 0).rate()
                    : correctingVerticalDirection
                    ? AquaticMovement.stepPitch(mob.getXRot(), pitchRate, targetPitch).rate()
                    : (float) -Math.toDegrees(depthGuidance.curvature() * speed);
            desiredRate = Mth.clamp(desiredRate, -AquaticMovement.MAX_PITCH_STEP_DEGREES_PER_TICK,
                    AquaticMovement.MAX_PITCH_STEP_DEGREES_PER_TICK);
            // Start braking before the hard pitch envelope. Waiting until the
            // final fractional degree would force the position clamp to discard
            // more angular rate than one server tick allows.
            float boundaryBuffer = Math.min(1.0F, AquaticMovement.MAX_PITCH_STEP_DEGREES_PER_TICK * 4.0F);
            float pitchAcceleration = AquaticMovement.MAX_PITCH_ACCELERATION_PER_TICK - 0.0001F;
            double upwardStoppingDistance = pitchRate < 0 ? pitchRate * pitchRate / (2 * pitchAcceleration) : 0;
            double downwardStoppingDistance = pitchRate > 0 ? pitchRate * pitchRate / (2 * pitchAcceleration) : 0;
            float activeUpwardLimit = activePitchLimit(true, directVerticalTarget);
            float activeDownwardLimit = activePitchLimit(false, directVerticalTarget);
            if (desiredRate < 0 && (mob.getXRot() <= -activeUpwardLimit + boundaryBuffer
                    || mob.getXRot() + activeUpwardLimit <= upwardStoppingDistance + 0.05)) desiredRate = 0;
            if (desiredRate > 0 && (mob.getXRot() >= activeDownwardLimit - boundaryBuffer
                    || activeDownwardLimit - mob.getXRot() <= downwardStoppingDistance + 0.05)) desiredRate = 0;
            float nextRate = Mth.approach(pitchRate, desiredRate, AquaticMovement.MAX_PITCH_ACCELERATION_PER_TICK);
            nextRate = Mth.clamp(nextRate,
                    AquaticMovement.stepPitch(mob.getXRot(), pitchRate, -activeUpwardLimit).rate(),
                    AquaticMovement.stepPitch(mob.getXRot(), pitchRate, activeDownwardLimit).rate());
            float accelerationMargin = AquaticMovement.MAX_PITCH_ACCELERATION_PER_TICK - 0.0001F;
            nextRate = Mth.clamp(nextRate, pitchRate - accelerationMargin, pitchRate + accelerationMargin);
            float nextPitch = Mth.clamp(mob.getXRot() + nextRate, -activeUpwardLimit, activeDownwardLimit);
            if (SpeciesSettingsService.hasTiltProfile(mob)) {
                nextPitch = Mth.clamp(tunedPitchStep(mob.getXRot(), pitchRate,
                        settling ? 0.0F : targetPitch).pitch(), -activeUpwardLimit, activeDownwardLimit);
            }
            Vec3 nextForward = AquaticMovement.forwardVector(mob.getYRot(), nextPitch);
            if (meaningfulVerticalError && Math.abs(nextForward.y) > 1.0e-8) {
                speed = Math.min(speed, Math.abs(remainingVerticalDistance) / Math.abs(nextForward.y));
            }
            Vec3 nextPowered = opposingPitch
                    ? limitVerticalTravel(nextForward.scale(speed)) : nextForward.scale(speed);
            if (directVerticalTarget) nextPowered = verticalOnly(nextPowered);
            if (speed <= 1.0e-8 || clearSegment(mob.position(), mob.position().add(nextPowered))) {
                pitchRate = nextPitch - mob.getXRot();
                mob.setXRot(nextPitch);
                forward = nextForward;
            } else if (correctingVerticalDirection) {
                // A body that is pitched into the floor or surface cannot translate while
                // correcting toward the destination. Let it rotate in place for this tick so
                // the next forward vector can clear the obstacle instead of repeating the
                // blocked opposing step forever.
                pitchRate = nextPitch - mob.getXRot();
                mob.setXRot(nextPitch);
                forward = nextForward;
                speed = 0.0D;
            }
        }
        Vec3 powered = opposingPitch ? limitVerticalTravel(forward.scale(speed)) : forward.scale(speed);
        if (directVerticalTarget) powered = verticalOnly(powered);
        mob.setDeltaMovement(external.add(powered));
        mob.move(MoverType.SELF, mob.getDeltaMovement());
        Vec3 afterCollision = mob.getDeltaMovement();
        powered = new Vec3(afterCollision.x == 0 ? 0 : powered.x,
                afterCollision.y == 0 ? 0 : powered.y, afterCollision.z == 0 ? 0 : powered.z);
        mob.setDeltaMovement(afterCollision.scale(friction));
        poweredCarry = powered.scale(friction);
    }

    private void travelConfigured(double acceleration, double friction, double horizontalCap, double speedFloor,
                                  Vec3 input) {
        Vec3 delta = mob.getDeltaMovement();
        Vec3 external = new Vec3(externalComponent(delta.x, poweredCarry.x),
                externalComponent(delta.y, poweredCarry.y), externalComponent(delta.z, poweredCarry.z));
        // AI movement controls set zza before the entity travel callback, but a few vanilla water
        // paths can still deliver a zero travel vector on the first tick of a new route. If the
        // controller has a live destination, that zero would combine with an empty carry and
        // permanently bootstrap at rest while the nose continues pitching. Own the forward input
        // for that state so a wanted route always has a finite forward propulsion source.
        boolean braking = mob instanceof AbstractSharkEntity<?> shark && shark.shouldBrakeForPrey(mob.getTarget());
        double propulsionInput = braking ? 0.0D : input.z;
        if (!braking && propulsionInput <= 0.0 && (operation == Operation.MOVE_TO
                || (settling && routeSpeedCap > 0))) {
            propulsionInput = 1.0;
        }
        Vec3 forward = AquaticMovement.forwardVector(mob.getYRot(), mob.getXRot());
        boolean meaningfulVerticalError = Math.abs(remainingVerticalDistance) > 0.05;
        Vec3 requested = configuredPoweredVelocity(forward, directVerticalTarget);
        double requestedMagnitude = requested.length();
        double horizontalReference = configuredHorizontalSpeedPerTick();
        double response = horizontalReference > 1.0e-8
                ? acceleration / horizontalReference : 0.25D;
        double speed = Math.max(0, poweredCarry.length()
                + requestedMagnitude * response * Math.max(0, propulsionInput));
        if (propulsionInput > 0) {
            speed = Math.max(speed, speedFloor);
            speed = Math.min(speed, requestedMagnitude);
        } else {
            speed = 0;
        }
        if (Double.isFinite(routeSpeedCap)) speed = Math.min(speed, routeSpeedCap);
        if ((propulsionInput > 0 || settling) && (depthGuidance != null || settling)) {
            boolean correctingVerticalDirection = meaningfulVerticalError
                    && forward.y * remainingVerticalDistance < -1.0e-6;
            float desiredRate = settling
                    ? AquaticMovement.stepPitch(mob.getXRot(), pitchRate, 0).rate()
                    : correctingVerticalDirection || directVerticalTarget || requestedMagnitude <= 1.0e-8
                    ? AquaticMovement.stepPitch(mob.getXRot(), pitchRate, targetPitch).rate()
                    : (float) -Math.toDegrees(depthGuidance.curvature() * speed);
            desiredRate = Mth.clamp(desiredRate, -AquaticMovement.MAX_PITCH_STEP_DEGREES_PER_TICK,
                    AquaticMovement.MAX_PITCH_STEP_DEGREES_PER_TICK);
            // Start braking before the hard pitch envelope. Waiting until the
            // final fractional degree would force the position clamp to discard
            // more angular rate than one server tick allows.
            float boundaryBuffer = Math.min(1.0F, AquaticMovement.MAX_PITCH_STEP_DEGREES_PER_TICK * 4.0F);
            float pitchAcceleration = AquaticMovement.MAX_PITCH_ACCELERATION_PER_TICK - 0.0001F;
            double upwardStoppingDistance = pitchRate < 0 ? pitchRate * pitchRate / (2 * pitchAcceleration) : 0;
            double downwardStoppingDistance = pitchRate > 0 ? pitchRate * pitchRate / (2 * pitchAcceleration) : 0;
            float activeUpwardLimit = activePitchLimit(true, directVerticalTarget);
            float activeDownwardLimit = activePitchLimit(false, directVerticalTarget);
            if (desiredRate < 0 && (mob.getXRot() <= -activeUpwardLimit + boundaryBuffer
                    || mob.getXRot() + activeUpwardLimit <= upwardStoppingDistance + 0.05)) desiredRate = 0;
            if (desiredRate > 0 && (mob.getXRot() >= activeDownwardLimit - boundaryBuffer
                    || activeDownwardLimit - mob.getXRot() <= downwardStoppingDistance + 0.05)) desiredRate = 0;
            float nextRate = Mth.approach(pitchRate, desiredRate, AquaticMovement.MAX_PITCH_ACCELERATION_PER_TICK);
            nextRate = Mth.clamp(nextRate,
                    AquaticMovement.stepPitch(mob.getXRot(), pitchRate, -activeUpwardLimit).rate(),
                    AquaticMovement.stepPitch(mob.getXRot(), pitchRate, activeDownwardLimit).rate());
            float accelerationMargin = AquaticMovement.MAX_PITCH_ACCELERATION_PER_TICK - 0.0001F;
            nextRate = Mth.clamp(nextRate, pitchRate - accelerationMargin, pitchRate + accelerationMargin);
            float nextPitch = Mth.clamp(mob.getXRot() + nextRate, -activeUpwardLimit, activeDownwardLimit);
            if (SpeciesSettingsService.hasTiltProfile(mob)) {
                nextPitch = Mth.clamp(tunedPitchStep(mob.getXRot(), pitchRate,
                        settling ? 0.0F : targetPitch).pitch(), -activeUpwardLimit, activeDownwardLimit);
            }
            Vec3 nextForward = AquaticMovement.forwardVector(mob.getYRot(), nextPitch);
            Vec3 nextRequested = configuredPoweredVelocity(nextForward, directVerticalTarget);
            speed = Math.min(speed, nextRequested.length());
            Vec3 nextPowered = scaleToMagnitude(nextRequested, speed);
            if (speed <= 1.0e-8 || clearSegment(mob.position(), mob.position().add(nextPowered))) {
                pitchRate = nextPitch - mob.getXRot();
                mob.setXRot(nextPitch);
                forward = nextForward;
            } else if (correctingVerticalDirection) {
                // A body that is pitched into the floor or surface cannot translate while
                // correcting toward the destination. Let it rotate in place for this tick so
                // the next forward vector can clear the obstacle instead of repeating the
                // blocked opposing step forever.
                pitchRate = nextPitch - mob.getXRot();
                mob.setXRot(nextPitch);
                forward = nextForward;
                speed = 0.0D;
            }
        }
        requested = configuredPoweredVelocity(forward, directVerticalTarget);
        speed = Math.min(speed, requested.length());
        Vec3 powered = scaleToMagnitude(requested, speed);
        if (!clearSegment(mob.position(), mob.position().add(powered))) {
            if (mob instanceof AbstractSharkEntity<?> && Math.abs(powered.y) > 1.0e-6D) {
                Vec3 leveled = new Vec3(powered.x, 0.0D, powered.z);
                if (leveled.lengthSqr() > 1.0e-8 && clearSegment(mob.position(), mob.position().add(leveled))) {
                    powered = leveled;
                    if ((powered.y >= 0.0D && mob.getXRot() < 0.0F) || mob.getXRot() > 0.0F) {
                        var levelStep = SpeciesSettingsService.hasTiltProfile(mob)
                                ? tunedPitchStep(mob.getXRot(), pitchRate, 0.0F)
                                : AquaticMovement.stepPitch(mob.getXRot(), pitchRate, 0.0F);
                        pitchRate = levelStep.pitch() - mob.getXRot();
                        mob.setXRot(levelStep.pitch());
                    }
                } else {
                    powered = Vec3.ZERO;
                }
            } else {
                powered = Vec3.ZERO;
            }
        }
        mob.setDeltaMovement(external.add(powered));
        mob.move(MoverType.SELF, mob.getDeltaMovement());
        Vec3 afterCollision = mob.getDeltaMovement();
        powered = new Vec3(afterCollision.x == 0 ? 0 : powered.x,
                afterCollision.y == 0 ? 0 : powered.y, afterCollision.z == 0 ? 0 : powered.z);
        mob.setDeltaMovement(afterCollision.scale(friction));
        poweredCarry = powered.scale(friction);
    }

    private float activePitchLimit(boolean upward, boolean vertical) {
        if (!SpeciesSettingsService.hasTiltProfile(mob)) {
            return vertical ? 90.0F : upward ? upwardLimit : downwardLimit;
        }
        return (float) SpeciesSettingsService.valueFor(mob,
                upward ? SpeciesSettingsService.Field.TILT_UP : SpeciesSettingsService.Field.TILT_DOWN,
                upward ? upwardLimit : downwardLimit);
    }

    private AquaticMovement.PitchStep tunedPitchStep(float pitch, float rate, float target) {
        float degreesPerSecond = (float) SpeciesSettingsService.valueFor(mob,
                SpeciesSettingsService.Field.TILT_RATE, 6.0D);
        return AquaticMovement.stepTunedPitch(pitch, rate, target, degreesPerSecond);
    }

    private static double externalComponent(double observed, double owned) {
        return observed == 0 && Math.abs(owned) < 0.003 ? 0 : observed - owned;
    }

    private Vec3 limitVerticalTravel(Vec3 powered) {
        double verticalCeiling = configuredVerticalSpeedPerTick();
        if (Math.abs(powered.y) <= verticalCeiling) return powered;
        return new Vec3(powered.x, Math.copySign(verticalCeiling, powered.y), powered.z);
    }

    private static Vec3 verticalOnly(Vec3 movement) {
        return new Vec3(0, movement.y, 0);
    }

    /** Builds the IFC 003 powered vector from the body direction without collapsing both axes
     * into one scalar speed. */
    private Vec3 configuredPoweredVelocity(Vec3 forward, boolean directVertical) {
        double horizontal = configuredHorizontalSpeedPerTick();
        double vertical = configuredVerticalSpeedPerTick();
        Vec3 requested = new Vec3(forward.x * horizontal, forward.y * vertical, forward.z * horizontal);
        if (directVertical) requested = verticalOnly(requested);
        if (depthGuidance != null && !settling
                && requested.y * remainingVerticalDistance >= 0.0D
                && Math.abs(requested.y) > Math.abs(remainingVerticalDistance)) {
            // Reaching the target depth must not brake the horizontal pursuit.
            requested = new Vec3(requested.x, remainingVerticalDistance, requested.z);
        }
        return requested;
    }

    private static Vec3 scaleToMagnitude(Vec3 vector, double magnitude) {
        if (magnitude <= 1.0e-8 || vector.lengthSqr() <= 1.0e-16) return Vec3.ZERO;
        return vector.scale(magnitude / vector.length());
    }

    private double configuredHorizontalSpeedPerTick() {
        double fallback = Math.abs(speedModifier * mob.getAttributeValue(Attributes.MOVEMENT_SPEED)
                * waterSpeedMultiplier);
        double value = SpeciesSettingsService.valueFor(mob, SpeciesSettingsService.Field.HORIZONTAL_SPEED,
                fallback * 20.0D);
        if (SpeciesSettingsService.sprintActive(mob)) {
            value *= SpeciesSettingsService.valueFor(mob, SpeciesSettingsService.Field.HORIZONTAL_SPRINT, 1.0D);
        }
        return Math.max(0.0D, value / 20.0D);
    }

    private double configuredVerticalSpeedPerTick() {
        double fallback = configuredHorizontalSpeedPerTick() * verticalSpeedRatio;
        double value = SpeciesSettingsService.valueFor(mob, SpeciesSettingsService.Field.VERTICAL_SPEED,
                fallback * 20.0D);
        if (SpeciesSettingsService.sprintActive(mob)) {
            value *= SpeciesSettingsService.valueFor(mob, SpeciesSettingsService.Field.VERTICAL_SPRINT, 1.0D);
        }
        return Math.max(0.0D, value / 20.0D);
    }

    private boolean isOpposingPitch(Vec3 forward) {
        return isOpposingPitch(forward, remainingVerticalDistance);
    }

    private boolean isOpposingPitch(Vec3 forward, double verticalDistance) {
        return Math.abs(verticalDistance) > 0.05
                && Math.abs(mob.getXRot()) > 0.05F
                && verticalDistance * forward.y < -1.0e-6;
    }
}
