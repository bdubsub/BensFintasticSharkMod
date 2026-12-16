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

/** Applies the full suit's landlike travel while the player remains in water, with a brief sprint swim-dash. */
public final class DiveTravelController {

    private static final String JUMP_LATCH = "bfs_dive_jump_latched";
    private static final String MODE_ACTIVE = "bfs_dive_mode_active";
    private static final String DASH_TICKS = "bfs_dive_dash_ticks";
    private static final String DASH_COOLDOWN = "bfs_dive_dash_cooldown";
    // Slightly slower than normal land walking (~80%) for heavy diving-suit weight on the seafloor.
    public static final float GROUND_ACCELERATION = 0.1728F;
    public static final float AIR_ACCELERATION = 0.015F;
    // Gradual weighted underwater gravity paired with water drag so descent is smooth instead of a sudden drop.
    public static final double GRAVITY = 0.032D;
    public static final double VERTICAL_WATER_DRAG = 0.86D;
    public static final double JUMP_IMPULSE = 0.37D;
    public static final double MAX_DOWNWARD_SPEED = -0.24D;
    private static final float AIR_HORIZONTAL_FRICTION = 0.86F;
    // Brief underwater swim-dash burst (default vanilla swim pose for short-distance travel).
    public static final int DASH_DURATION_TICKS = 16;
    public static final int DASH_COOLDOWN_TICKS = 45;
    public static final double DASH_SPEED = 0.34D;
    private static final double DASH_DRAG = 0.88D;

    private DiveTravelController() {
    }

    public static boolean isSwimDashing(Player player) {
        return player.getPersistentData().getInt(DASH_TICKS) > 0;
    }

    public static boolean isDashReady(Player player) {
        CompoundTag persistent = player.getPersistentData();
        return persistent.getInt(DASH_TICKS) <= 0 && persistent.getInt(DASH_COOLDOWN) <= 0;
    }

    public static float dashMeterRatio(Player player) {
        CompoundTag persistent = player.getPersistentData();
        int dashTicks = persistent.getInt(DASH_TICKS);
        if (dashTicks > 0) {
            return Mth.clamp(dashTicks / (float) DASH_DURATION_TICKS, 0.0F, 1.0F);
        }
        int cooldown = persistent.getInt(DASH_COOLDOWN);
        if (cooldown > 0) {
            return Mth.clamp(1.0F - (cooldown / (float) DASH_COOLDOWN_TICKS), 0.0F, 1.0F);
        }
        return 1.0F;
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
        int dashTicks = persistent.getInt(DASH_TICKS);
        int dashCooldown = persistent.getInt(DASH_COOLDOWN);
        if (dashCooldown > 0) {
            dashCooldown--;
            persistent.putInt(DASH_COOLDOWN, dashCooldown);
        }

        boolean wantsDash = player.isSprinting() && input.z > 0.05D && eligibility.submergedEyes();
        if (dashTicks == 0 && dashCooldown == 0 && wantsDash) {
            dashTicks = DASH_DURATION_TICKS;
            persistent.putInt(DASH_TICKS, dashTicks);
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
                Vec3 targetVel = dir.scale(DASH_SPEED);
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
                ? GROUND_ACCELERATION * player.getSpeed() / (blockFriction * blockFriction * blockFriction)
                : AIR_ACCELERATION;
        player.moveRelative(movementSpeed, input);

        Vec3 velocity = player.getDeltaMovement();
        double vertical = jumpEdge
                ? JUMP_IMPULSE
                : player.isNoGravity() ? velocity.y : Math.max(velocity.y - GRAVITY, MAX_DOWNWARD_SPEED);
        Vec3 requestedMovement = new Vec3(velocity.x, vertical, velocity.z);
        player.setDeltaMovement(requestedMovement);
        player.move(MoverType.SELF, requestedMovement);

        Vec3 afterMove = player.getDeltaMovement();
        if (player.onGround() && afterMove.y < 0.0D) {
            vertical = 0.0D;
        } else if (!player.isNoGravity()) {
            vertical = Math.max(afterMove.y * VERTICAL_WATER_DRAG, MAX_DOWNWARD_SPEED);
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
        persistent.putInt(DASH_COOLDOWN, DASH_COOLDOWN_TICKS);
        player.setSwimming(false);
        player.setSprinting(false);
        player.setForcedPose(player.isCrouching() ? Pose.CROUCHING : Pose.STANDING);
    }

    private static void clearDashState(Player player) {
        CompoundTag persistent = player.getPersistentData();
        persistent.remove(DASH_TICKS);
        persistent.remove(DASH_COOLDOWN);
    }

    private static void clearJumpLatch(Player player) {
        player.getPersistentData().remove(JUMP_LATCH);
    }
}
