package tfar.bensfintasticsharks.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Proactive full-hitbox lookahead for shark pursuits.
 *
 * <p>Sweeps the shark's scaled collision box plus the pitch controller's clearance envelope ahead
 * of the shark before physical contact occurs, selecting a two-leg water portal over, under, or
 * around obstructing blocks while preserving lateral/vertical side commitment across ticks.</p>
 */
public final class SharkPursuitObstacleAvoidance {

    private static final double SURFACE_CLEARANCE = 0.35D;
    private static final double[] VERTICAL_OFFSETS = {1.5D, -1.5D, 2.75D, -2.75D, 4.0D, -4.0D, 5.5D, -5.5D, 7.0D, -7.0D};
    private static final double[] LATERAL_OFFSETS = {-2.5D, 2.5D, -3.75D, 3.75D, -5.25D, 5.25D, -6.75D, 6.75D};
    private static final double[][] DIAGONAL_OFFSETS = {
            {-2.75D, 2.0D}, {2.75D, 2.0D},
            {-2.75D, -2.0D}, {2.75D, -2.0D},
            {-4.25D, 3.25D}, {4.25D, 3.25D},
            {-4.25D, -3.25D}, {4.25D, -3.25D}
    };

    private SharkPursuitObstacleAvoidance() {
    }

    public record AvoidanceResult(Vec3 waypoint, boolean avoiding, int lateralSign, int verticalSign) {
    }

    public static AvoidanceResult resolvePursuitWaypoint(AbstractSharkEntity<?> shark,
                                                         Vec3 desiredGoal,
                                                         int preferredLateralSign,
                                                         int preferredVerticalSign) {
        Vec3 origin = shark.position();
        Vec3 toGoal = desiredGoal.subtract(origin);
        double goalDist = toGoal.length();
        if (goalDist < 0.75D || !shark.isInWater()) {
            return new AvoidanceResult(desiredGoal, false, 0, 0);
        }

        double lookahead = Math.min(goalDist, Math.max(5.5D, shark.getBbWidth() * 2.5D + 2.0D));
        Vec3 dir3d = toGoal.scale(1.0D / goalDist);
        Vec3 lookEnd = origin.add(dir3d.scale(lookahead));

        double firstBlockedDist = findFirstBlockedDistance(shark, origin, lookEnd);
        if (firstBlockedDist < 0.0D) {
            return new AvoidanceResult(desiredGoal, false, 0, 0);
        }

        Vec3 horizRaw = new Vec3(toGoal.x, 0.0D, toGoal.z);
        Vec3 horizDir = horizRaw.lengthSqr() > 1.0e-4D
                ? horizRaw.normalize()
                : AquaticMovement.forwardVector(shark.getYRot(), 0.0F);
        Vec3 rightDir = new Vec3(-horizDir.z, 0.0D, horizDir.x);

        double preObstacleFwd = Math.max(0.15D, firstBlockedDist - 0.40D);
        double nearShiftFwd = 0.12D;
        double throughFwd = Math.min(lookahead, firstBlockedDist + shark.getBbWidth() * 0.85D + 1.5D);
        double[] forwardCandidates = firstBlockedDist < 1.8D
                ? new double[]{nearShiftFwd, preObstacleFwd, throughFwd}
                : new double[]{preObstacleFwd, throughFwd, nearShiftFwd};

        double passSpan = Math.max(3.25D, shark.getBbWidth() + 2.75D);

        Vec3 bestWaypoint = null;
        double bestScore = Double.POSITIVE_INFINITY;
        int bestLatSign = 0;
        int bestVertSign = 0;

        for (double fwd : forwardCandidates) {
            Vec3 base = origin.add(horizDir.scale(fwd));

            for (double dy : VERTICAL_OFFSETS) {
                CandidateScore evaluated = evaluateCandidate(shark, origin, desiredGoal, horizDir,
                        base.add(0.0D, dy, 0.0D), passSpan, 0, dy > 0 ? 1 : -1,
                        preferredLateralSign, preferredVerticalSign);
                if (evaluated != null && evaluated.score < bestScore) {
                    bestScore = evaluated.score;
                    bestWaypoint = evaluated.waypoint;
                    bestLatSign = 0;
                    bestVertSign = dy > 0 ? 1 : -1;
                }
            }

            for (double lat : LATERAL_OFFSETS) {
                int latSign = lat > 0 ? 1 : -1;
                CandidateScore evaluated = evaluateCandidate(shark, origin, desiredGoal, horizDir,
                        base.add(rightDir.scale(lat)), passSpan, latSign, 0,
                        preferredLateralSign, preferredVerticalSign);
                if (evaluated != null && evaluated.score < bestScore) {
                    bestScore = evaluated.score;
                    bestWaypoint = evaluated.waypoint;
                    bestLatSign = latSign;
                    bestVertSign = 0;
                }
            }

            for (double[] diag : DIAGONAL_OFFSETS) {
                double lat = diag[0];
                double dy = diag[1];
                int latSign = lat > 0 ? 1 : -1;
                int vertSign = dy > 0 ? 1 : -1;
                CandidateScore evaluated = evaluateCandidate(shark, origin, desiredGoal, horizDir,
                        base.add(rightDir.scale(lat)).add(0.0D, dy, 0.0D), passSpan, latSign, vertSign,
                        preferredLateralSign, preferredVerticalSign);
                if (evaluated != null && evaluated.score < bestScore) {
                    bestScore = evaluated.score;
                    bestWaypoint = evaluated.waypoint;
                    bestLatSign = latSign;
                    bestVertSign = vertSign;
                }
            }
        }

        // Also check A* navigation path nodes if SwimNodeEvaluator already found a clear water corner.
        var path = shark.getNavigation().getPath();
        if (path != null && !path.isDone()) {
            int maxIdx = Math.min(path.getNodeCount(), path.getNextNodeIndex() + 4);
            for (int idx = path.getNextNodeIndex(); idx < maxIdx; idx++) {
                Vec3 nodePos = path.getEntityPosAtNode(shark, idx);
                if (nodePos.distanceToSqr(origin) < 1.0D) continue;
                CandidateScore evaluated = evaluateCandidate(shark, origin, desiredGoal, horizDir,
                        nodePos, passSpan * 0.75D, preferredLateralSign, preferredVerticalSign,
                        preferredLateralSign, preferredVerticalSign);
                if (evaluated != null && evaluated.score < bestScore) {
                    bestScore = evaluated.score;
                    bestWaypoint = evaluated.waypoint;
                }
            }
        }

        if (bestWaypoint != null) {
            return new AvoidanceResult(bestWaypoint, true, bestLatSign, bestVertSign);
        }
        return new AvoidanceResult(desiredGoal, false, 0, 0);
    }

    private record CandidateScore(Vec3 waypoint, double score) {
    }

    private static CandidateScore evaluateCandidate(AbstractSharkEntity<?> shark,
                                                    Vec3 origin,
                                                    Vec3 desiredGoal,
                                                    Vec3 horizDir,
                                                    Vec3 rawCandidate,
                                                    double passSpan,
                                                    int latSign,
                                                    int vertSign,
                                                    int preferredLateralSign,
                                                    int preferredVerticalSign) {
        Vec3 candidate = clampBelowSurface(shark, rawCandidate);
        if (candidate.distanceToSqr(origin) < 0.30D) return null;
        if (!isSweptCorridorClear(shark, origin, candidate)) return null;

        Vec3 passPoint = clampBelowSurface(shark, candidate.add(horizDir.scale(passSpan)));
        boolean passesObstacle = isSweptCorridorClear(shark, candidate, passPoint);

        boolean opensTowardGoal = false;
        if (passesObstacle) {
            Vec3 toFinal = desiredGoal.subtract(passPoint);
            double rem = toFinal.length();
            if (rem < 1.0D) {
                opensTowardGoal = true;
            } else {
                Vec3 probeGoal = clampBelowSurface(shark,
                        passPoint.add(toFinal.scale(Math.min(3.0D, rem) / rem)));
                opensTowardGoal = isSweptCorridorClear(shark, passPoint, probeGoal);
            }
        }

        Vec3 step = candidate.subtract(origin);
        double horizStep = step.horizontalDistance();
        double vertStep = Math.abs(step.y);

        double score = origin.distanceTo(candidate) * 0.45D + passPoint.distanceTo(desiredGoal) * 0.85D;
        if (passesObstacle) {
            score -= 120.0D;
        }
        if (opensTowardGoal) {
            score -= 30.0D;
        }
        // Penalize overly steep non-vertical chords that exceed the 45-degree pitch envelope.
        double directVerticalThreshold = Math.max(0.25D, shark.getBbWidth() * 0.2D);
        if (horizStep > directVerticalThreshold && vertStep > horizStep * 1.05D + 0.35D) {
            score += (vertStep - horizStep) * 6.0D;
        }
        if (preferredLateralSign != 0 && latSign == preferredLateralSign) {
            score -= 4.5D;
        }
        if (preferredVerticalSign != 0 && vertSign == preferredVerticalSign) {
            score -= 4.5D;
        }
        return new CandidateScore(candidate, score);
    }

    public static double findFirstBlockedDistance(AbstractSharkEntity<?> shark, Vec3 from, Vec3 to) {
        Vec3 displacement = to.subtract(from);
        double total = displacement.length();
        if (total < 1.0e-4D) return -1.0D;
        int samples = Math.max(2, (int) Math.ceil(total * 2.5D));
        boolean rising = displacement.y > 1.0e-4D;
        for (int i = 1; i <= samples; i++) {
            double frac = i / (double) samples;
            Vec3 pos = from.add(displacement.scale(frac));
            AABB env = sharkEnvelope(shark, pos);
            if (!shark.level().noCollision(shark, env) || !isSubmerged(shark.level(), env, rising)) {
                return total * ((i - 1) / (double) samples);
            }
        }
        return -1.0D;
    }

    public static boolean isSweptCorridorClear(AbstractSharkEntity<?> shark, Vec3 from, Vec3 to) {
        return findFirstBlockedDistance(shark, from, to) < 0.0D;
    }

    private static Vec3 clampBelowSurface(AbstractSharkEntity<?> shark, Vec3 candidate) {
        AABB env = sharkEnvelope(shark, candidate);
        if (isSubmerged(shark.level(), env, true)) {
            return candidate;
        }
        for (int step = 1; step <= 8; step++) {
            Vec3 lowered = candidate.add(0.0D, -step * 0.25D, 0.0D);
            AABB loweredEnv = sharkEnvelope(shark, lowered);
            if (!shark.level().noCollision(shark, loweredEnv)) break;
            if (isSubmerged(shark.level(), loweredEnv, true)) {
                return lowered;
            }
        }
        return candidate;
    }

    private static AABB sharkEnvelope(AbstractSharkEntity<?> shark, Vec3 position) {
        AABB local = shark.getBoundingBox().move(position.subtract(shark.position())).deflate(0.01D);
        double horizontalMargin = Math.max(0.06D, shark.getBbWidth() * 0.09D);
        double verticalMargin = Math.max(0.05D, shark.getBbHeight() * 0.09D);
        AABB inflated = local.inflate(horizontalMargin, verticalMargin, horizontalMargin);
        return inflated.setMinY(local.minY);
    }

    private static boolean isSubmerged(Level level, AABB envelope, boolean requireSurfaceClearance) {
        double topY = requireSurfaceClearance ? envelope.maxY + SURFACE_CLEARANCE : envelope.maxY;
        double[] xs = {envelope.minX, envelope.getCenter().x, envelope.maxX};
        double[] ys = {envelope.minY, (envelope.minY + envelope.maxY) * 0.5D, envelope.maxY};
        double[] zs = {envelope.minZ, envelope.getCenter().z, envelope.maxZ};
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (double x : xs) {
            for (double z : zs) {
                for (double y : ys) {
                    if (!isBelowWater(level, cursor.set(x, y, z), y)) return false;
                }
                if (requireSurfaceClearance && !isBelowWater(level, cursor.set(x, topY, z), topY)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isBelowWater(Level level, BlockPos pos, double y) {
        var fluid = level.getFluidState(pos);
        return fluid.is(FluidTags.WATER) && y < pos.getY() + fluid.getHeight(level, pos);
    }
}
