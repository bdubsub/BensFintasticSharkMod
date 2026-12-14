package tfar.bensfintasticsharks.dive;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerPlayer;
import tfar.bensfintasticsharks.debug.BfsDebugManager;
import tfar.bensfintasticsharks.mixin.LivingEntityJumpingAccessor;

/** Applies the full suit's landlike travel while the player remains in water. */
public final class DiveTravelController {

    private static final String JUMP_LATCH = "bfs_dive_jump_latched";
    private static final String MODE_ACTIVE = "bfs_dive_mode_active";
    // Slightly slower than normal land walking (~80%) for heavy diving-suit weight on the seafloor.
    public static final float GROUND_ACCELERATION = 0.1728F;
    public static final float AIR_ACCELERATION = 0.015F;
    // Gradual weighted underwater gravity paired with water drag so descent is smooth instead of a sudden drop.
    public static final double GRAVITY = 0.032D;
    public static final double VERTICAL_WATER_DRAG = 0.86D;
    public static final double JUMP_IMPULSE = 0.37D;
    public static final double MAX_DOWNWARD_SPEED = -0.24D;
    private static final float AIR_HORIZONTAL_FRICTION = 0.86F;

    private DiveTravelController() {
    }

    public static boolean apply(Player player, Vec3 input) {
        DiveSuitEligibility.Result eligibility = DiveSuitEligibility.evaluate(player);
        Vec3 beforeVelocity = player.getDeltaMovement();
        boolean supported = !(player instanceof ServerPlayer) || DiveOxygenManager.supportsSchema(player);
        if (!eligibility.eligible() || !supported) {
            clearJumpLatch(player);
            player.getPersistentData().remove(MODE_ACTIVE);
            if (player instanceof ServerPlayer serverPlayer) {
                BfsDebugManager.recordDiveTravel(serverPlayer, eligibility, false,
                        supported ? "ineligible" : "schema_unsupported", input,
                        beforeVelocity, player.getDeltaMovement(), false);
            }
            return false;
        }

        boolean jumping = ((LivingEntityJumpingAccessor) player).bfs$isJumping();
        CompoundTag persistent = player.getPersistentData();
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

    private static void clearJumpLatch(Player player) {
        player.getPersistentData().remove(JUMP_LATCH);
    }
}
