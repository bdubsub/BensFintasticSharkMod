package tfar.bensfintasticsharks.dive;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerPlayer;
import tfar.bensfintasticsharks.debug.BfsDebugManager;
import tfar.bensfintasticsharks.mixin.LivingEntityJumpingAccessor;

/** Applies the full suit's landlike travel while in water, with sprint swim-dash and Dive Suit enchant twists. */
public final class DiveTravelController {

    private static final String JUMP_LATCH = "bfs_dive_jump_latched";
    private static final String MODE_ACTIVE = "bfs_dive_mode_active";
    private static final String DASH_TICKS = "bfs_dive_dash_ticks";
    private static final String DASH_COOLDOWN = "bfs_dive_dash_cooldown";
    private static final String DASH_SPENT = "bfs_dive_dash_spent";
    private static final String DASH_CHAIN_GAP = "bfs_dive_dash_chain_gap";
    private static final String VENT_SURGE_TICKS = "bfs_dive_vent_surge_ticks";
    // Slightly slower than normal land walking (~80%) for heavy diving-suit weight on the seafloor.
    public static final float GROUND_ACCELERATION = 0.1728F;
    public static final float DEPTH_STRIDER_WALK_BONUS_PER_LEVEL = 0.12F;
    public static final float SWIFT_SNEAK_CROUCH_BONUS_PER_LEVEL = 0.25F;
    public static final float VENT_SURGE_SPEED_MULTIPLIER = 1.25F;
    public static final int VENT_SURGE_DURATION_TICKS = 100;
    public static final float AIR_ACCELERATION = 0.015F;
    // Gradual weighted underwater gravity paired with water drag so descent is smooth instead of a sudden drop.
    public static final double GRAVITY = 0.032D;
    public static final double VERTICAL_WATER_DRAG = 0.86D;
    public static final double JUMP_IMPULSE = 0.37D;
    public static final double MAX_DOWNWARD_SPEED = -0.24D;
    private static final float AIR_HORIZONTAL_FRICTION = 0.86F;
    // Brief underwater swim-dash burst (default vanilla swim pose for short-distance travel).
    public static final int MAX_DASH_CAP = 3;
    public static final int DASH_DURATION_TICKS = 16;
    public static final int DASH_COOLDOWN_TICKS = 45;
    public static final int DASH_CHAIN_GAP_TICKS = 8;
    /** O2 vented per Swim-Dash (5 seconds) — trading oxygen reserve for underwater speed. */
    public static final int DASH_OXYGEN_COST_TICKS = 100;
    public static final double DASH_SPEED = 0.34D;
    private static final double DASH_DRAG = 0.88D;

    private DiveTravelController() {
    }

    public static int depthStriderLevel(Player player) {
        return DiveSuitEligibility.depthStriderLevel(player);
    }

    /** Base 1 swim-dash cell, +1 per Depth Strider level on Dive Boots, capped at 3 cells total. */
    public static int maxDashCharges(Player player) {
        return Math.min(MAX_DASH_CAP, 1 + depthStriderLevel(player));
    }

    public static int availableDashCharges(Player player) {
        if (player == null) return 0;
        int max = maxDashCharges(player);
        int spent = Mth.clamp(player.getPersistentData().getInt(DASH_SPENT), 0, max);
        return Math.max(0, max - spent);
    }

    public static void refillAllDashCharges(Player player) {
        if (player == null) return;
        CompoundTag persistent = player.getPersistentData();
        persistent.putInt(DASH_SPENT, 0);
        persistent.putInt(DASH_COOLDOWN, 0);
    }

    public static void grantVentSurge(Player player, int ticks) {
        if (player == null || ticks <= 0) return;
        CompoundTag persistent = player.getPersistentData();
        persistent.putInt(VENT_SURGE_TICKS, Math.max(persistent.getInt(VENT_SURGE_TICKS), ticks));
    }

    public static boolean hasVentSurge(Player player) {
        return player != null && player.getPersistentData().getInt(VENT_SURGE_TICKS) > 0;
    }

    public static float effectiveGroundAcceleration(Player player) {
        float speed = GROUND_ACCELERATION * (1.0F + DEPTH_STRIDER_WALK_BONUS_PER_LEVEL * depthStriderLevel(player));
        if (player != null && player.isCrouching()) {
            speed *= 1.0F + SWIFT_SNEAK_CROUCH_BONUS_PER_LEVEL * DiveSuitEligibility.swiftSneakLevel(player);
        }
        if (hasVentSurge(player)) {
            speed *= VENT_SURGE_SPEED_MULTIPLIER;
        }
        return speed;
    }

    public static double effectiveGravity(Player player) {
        int ff = DiveSuitEligibility.featherFallingLevel(player);
        return GRAVITY * (1.0D - 0.10D * ff);
    }

    public static double effectiveMaxDownwardSpeed(Player player) {
        int ff = DiveSuitEligibility.featherFallingLevel(player);
        return MAX_DOWNWARD_SPEED * (1.0D - 0.10D * ff);
    }

    public static double effectiveJumpImpulse(Player player) {
        int ff = DiveSuitEligibility.featherFallingLevel(player);
        return JUMP_IMPULSE * (1.0D + 0.15D * ff);
    }

    public static double effectiveDashSpeed(Player player) {
        double speed = DASH_SPEED;
        if (DiveSuitEligibility.respirationLevel(player) > 0) {
            speed *= 0.90D; // Closed-circuit rebreather trade-off: endurance over burst speed
        }
        if (hasVentSurge(player)) {
            speed *= VENT_SURGE_SPEED_MULTIPLIER;
        }
        return speed;
    }

    public static boolean isSwimDashing(Player player) {
        return player.getPersistentData().getInt(DASH_TICKS) > 0;
    }

    public static boolean isDashReady(Player player) {
        CompoundTag persistent = player.getPersistentData();
        return persistent.getInt(DASH_TICKS) <= 0
                && persistent.getInt(DASH_CHAIN_GAP) <= 0
                && availableDashCharges(player) > 0;
    }

    public static float dashMeterRatio(Player player) {
        CompoundTag persistent = player.getPersistentData();
        int dashTicks = persistent.getInt(DASH_TICKS);
        if (dashTicks > 0) {
            return Mth.clamp(dashTicks / (float) DASH_DURATION_TICKS, 0.0F, 1.0F);
        }
        int max = maxDashCharges(player);
        int spent = Mth.clamp(persistent.getInt(DASH_SPENT), 0, max);
        int available = max - spent;
        if (available >= max) {
            return 1.0F;
        }
        int cooldown = Mth.clamp(persistent.getInt(DASH_COOLDOWN), 0, DASH_COOLDOWN_TICKS);
        float rechargeProgress = 1.0F - (cooldown / (float) DASH_COOLDOWN_TICKS);
        return Mth.clamp((available + rechargeProgress) / (float) max, 0.0F, 1.0F);
    }

    /** Per-cell fill ratio (0..1) for segmented multi-dash HUD cells (index 0..maxDashCharges-1). */
    public static float dashCellFillRatio(Player player, int cellIndex) {
        CompoundTag persistent = player.getPersistentData();
        int max = maxDashCharges(player);
        int spent = Mth.clamp(persistent.getInt(DASH_SPENT), 0, max);
        int available = max - spent;
        if (cellIndex < available) {
            return 1.0F;
        }
        int dashTicks = persistent.getInt(DASH_TICKS);
        if (cellIndex == available && dashTicks > 0) {
            return Mth.clamp(dashTicks / (float) DASH_DURATION_TICKS, 0.0F, 1.0F);
        }
        if (cellIndex == available && dashTicks <= 0 && spent > 0) {
            int cooldown = Mth.clamp(persistent.getInt(DASH_COOLDOWN), 0, DASH_COOLDOWN_TICKS);
            return Mth.clamp(1.0F - (cooldown / (float) DASH_COOLDOWN_TICKS), 0.0F, 1.0F);
        }
        return 0.0F;
    }

    public static boolean apply(Player player, Vec3 input) {
        DiveSuitEligibility.Result eligibility = DiveSuitEligibility.evaluate(player);
        Vec3 beforeVelocity = player.getDeltaMovement();
        boolean supported = !(player instanceof ServerPlayer) || DiveOxygenManager.supportsSchema(player);
        if (!eligibility.eligible() || !supported) {
            clearJumpLatch(player);
            clearDashState(player);
            player.getPersistentData().remove(MODE_ACTIVE);
            if (player instanceof ServerPlayer serverPlayer) {
                BfsDebugManager.recordDiveTravel(serverPlayer, eligibility, false,
                        supported ? "ineligible" : "schema_unsupported", input,
                        beforeVelocity, player.getDeltaMovement(), false);
            }
            return false;
        }

        CompoundTag persistent = player.getPersistentData();
        int surge = persistent.getInt(VENT_SURGE_TICKS);
        if (surge > 0) {
            persistent.putInt(VENT_SURGE_TICKS, surge - 1);
        }

        int maxCharges = maxDashCharges(player);
        int dashTicks = persistent.getInt(DASH_TICKS);
        int dashSpent = Mth.clamp(persistent.getInt(DASH_SPENT), 0, maxCharges);
        int dashCooldown = persistent.getInt(DASH_COOLDOWN);
        int chainGap = persistent.getInt(DASH_CHAIN_GAP);

        if (chainGap > 0) {
            chainGap--;
            persistent.putInt(DASH_CHAIN_GAP, chainGap);
        }

        // Recharge one spent dash cell every DASH_COOLDOWN_TICKS while not mid-dash.
        if (dashTicks == 0 && dashSpent > 0) {
            if (dashCooldown > 0) {
                dashCooldown--;
            }
            if (dashCooldown <= 0) {
                dashSpent = Math.max(0, dashSpent - 1);
                dashCooldown = dashSpent > 0 ? DASH_COOLDOWN_TICKS : 0;
            }
            persistent.putInt(DASH_SPENT, dashSpent);
            persistent.putInt(DASH_COOLDOWN, dashCooldown);
        } else if (dashSpent == 0 && dashCooldown != 0) {
            dashCooldown = 0;
            persistent.putInt(DASH_COOLDOWN, 0);
        }

        // Swift Sneak trade-off: silent crouching disables noisy Swim-Dash bursts.
        boolean wantsDash = player.isSprinting()
                && !player.isCrouching()
                && input.z > 0.05D
                && eligibility.submergedEyes();
        if (dashTicks == 0 && chainGap == 0 && dashSpent < maxCharges && wantsDash) {
            dashTicks = DASH_DURATION_TICKS;
            dashSpent = Math.min(maxCharges, dashSpent + 1);
            if (dashCooldown <= 0) {
                dashCooldown = DASH_COOLDOWN_TICKS;
            }
            persistent.putInt(DASH_TICKS, dashTicks);
            persistent.putInt(DASH_SPENT, dashSpent);
            persistent.putInt(DASH_COOLDOWN, dashCooldown);
            // Trading speed for oxygen: venting thruster burst spends 5s of O2 on the server.
            if (!player.level().isClientSide) {
                DiveOxygenManager.consumeReserve(player, DASH_OXYGEN_COST_TICKS);
            }
            player.playSound(SoundEvents.PLAYER_SWIM, 0.55F, 1.05F);
        }

        if (dashTicks > 0) {
            if (input.z <= 0.01D) {
                endDash(player, persistent);
            } else {
                dashTicks--;
                persistent.putInt(DASH_TICKS, dashTicks);
                persistent.putBoolean(MODE_ACTIVE, true);
                player.setSwimming(true);
                player.setForcedPose(Pose.SWIMMING);
                player.setPose(Pose.SWIMMING);

                Vec3 look = player.getLookAngle();
                double verticalLook = Mth.clamp(look.y, -0.55D, 0.55D);
                Vec3 dir = new Vec3(look.x, verticalLook, look.z);
                if (dir.lengthSqr() > 1.0E-6D) {
                    dir = dir.normalize();
                }
                Vec3 targetVel = dir.scale(effectiveDashSpeed(player));
                Vec3 blended = beforeVelocity.scale(0.35D).add(targetVel.scale(0.65D));
                player.setDeltaMovement(blended);
                player.move(MoverType.SELF, blended);
                Vec3 afterDash = player.getDeltaMovement();
                player.setDeltaMovement(afterDash.x * DASH_DRAG, afterDash.y * DASH_DRAG, afterDash.z * DASH_DRAG);
                player.calculateEntityAnimation(false);

                if (dashTicks == 0) {
                    endDash(player, persistent);
                }
                if (player instanceof ServerPlayer serverPlayer) {
                    BfsDebugManager.recordDiveTravel(serverPlayer, eligibility, true, "swim_dash", input,
                            beforeVelocity, player.getDeltaMovement(), false);
                }
                return true;
            }
        }

        if (player.isSwimming()) {
            player.setSwimming(false);
        }

        boolean jumping = ((LivingEntityJumpingAccessor) player).bfs$isJumping();
        boolean enteringMode = !persistent.getBoolean(MODE_ACTIVE);
        boolean jumpEdge = !enteringMode && jumping && !persistent.getBoolean(JUMP_LATCH) && player.onGround();
        persistent.putBoolean(MODE_ACTIVE, true);
        persistent.putBoolean(JUMP_LATCH, jumping);
        if (enteringMode && player.getDeltaMovement().y > 0.0D) {
            player.setDeltaMovement(player.getDeltaMovement().x, 0.0D, player.getDeltaMovement().z);
        }

        float blockFriction = player.level()
                .getBlockState(player.blockPosition().below())
                .getBlock()
                .getFriction();
        float movementSpeed = player.onGround()
                ? effectiveGroundAcceleration(player) * player.getSpeed() / (blockFriction * blockFriction * blockFriction)
                : AIR_ACCELERATION;
        player.moveRelative(movementSpeed, input);

        double gravity = effectiveGravity(player);
        double maxDown = effectiveMaxDownwardSpeed(player);
        double jumpImpulse = effectiveJumpImpulse(player);

        Vec3 velocity = player.getDeltaMovement();
        double vertical = jumpEdge
                ? jumpImpulse
                : player.isNoGravity() ? velocity.y : Math.max(velocity.y - gravity, maxDown);
        Vec3 requestedMovement = new Vec3(velocity.x, vertical, velocity.z);
        player.setDeltaMovement(requestedMovement);
        player.move(MoverType.SELF, requestedMovement);

        Vec3 afterMove = player.getDeltaMovement();
        if (player.onGround() && afterMove.y < 0.0D) {
            vertical = 0.0D;
        } else if (!player.isNoGravity()) {
            vertical = Math.max(afterMove.y * VERTICAL_WATER_DRAG, maxDown);
        } else {
            vertical = afterMove.y;
        }
        float horizontalFriction = player.onGround() ? blockFriction * 0.91F : AIR_HORIZONTAL_FRICTION;
        player.setDeltaMovement(afterMove.x * horizontalFriction, vertical, afterMove.z * horizontalFriction);
        player.calculateEntityAnimation(false);
        if (player instanceof ServerPlayer serverPlayer) {
            BfsDebugManager.recordDiveTravel(serverPlayer, eligibility, true, "applied", input,
                    beforeVelocity, player.getDeltaMovement(), jumpEdge);
        }
        return true;
    }

    private static void endDash(Player player, CompoundTag persistent) {
        persistent.putInt(DASH_TICKS, 0);
        if (persistent.getInt(DASH_COOLDOWN) <= 0) {
            persistent.putInt(DASH_COOLDOWN, DASH_COOLDOWN_TICKS);
        }
        persistent.putInt(DASH_CHAIN_GAP, DASH_CHAIN_GAP_TICKS);
        player.setSwimming(false);
        player.setSprinting(false);
        player.setForcedPose(player.isCrouching() ? Pose.CROUCHING : Pose.STANDING);
    }

    private static void clearDashState(Player player) {
        CompoundTag persistent = player.getPersistentData();
        persistent.remove(DASH_TICKS);
        persistent.remove(DASH_COOLDOWN);
        persistent.remove(DASH_SPENT);
        persistent.remove(DASH_CHAIN_GAP);
        persistent.remove(VENT_SURGE_TICKS);
    }

    private static void clearJumpLatch(Player player) {
        player.getPersistentData().remove(JUMP_LATCH);
    }
}
