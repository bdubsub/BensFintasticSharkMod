package tfar.bensfintasticsharks.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

public class TigerSharkEntityForge extends TigerSharkEntity implements GeoEntity {

    private static final double SWIM_MOVEMENT_EPSILON = 1.0e-4;
    private static final double VISUAL_MOVEMENT_EPSILON = 4.0e-4;

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.tigershark.idle");
    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("animation.tigershark.swim_new");
    private static final RawAnimation FAST_SWIM = RawAnimation.begin().thenLoop("animation.tigershark.fast_swim_new");
    private static final RawAnimation BITE = RawAnimation.begin().then("animation.tigershark.bite_new2", Animation.LoopType.PLAY_ONCE);
    private static final RawAnimation THRASH = RawAnimation.begin().thenLoop("animation.tigershark.thrash");
    private static final RawAnimation BEACHED = RawAnimation.begin().thenLoop("animation.tigershark.beached");
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("animation.tigershark.death");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private boolean itemBiteQueued;
    private int visuallyStillTicks;

    public TigerSharkEntityForge(EntityType<TigerSharkEntity> type, Level level) {
        super(type, level);
    }

    static boolean hasActiveGrab(int grabTimer, boolean hasLivingPassenger) {
        return EntityAnimationPredicates.hasActiveGrab(grabTimer, hasLivingPassenger);
    }

    private boolean hasLivingGrabPassenger() {
        return getPassengers().stream()
                .anyMatch(passenger -> passenger instanceof LivingEntity living && living.isAlive());
    }

    boolean isVisuallyMoving() {
        return getDeltaMovement().lengthSqr() > SWIM_MOVEMENT_EPSILON
                || (level().isClientSide && visuallyStillTicks < 4);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            double dx = getX() - xo;
            double dy = getY() - yo;
            double dz = getZ() - zo;
            visuallyStillTicks = dx * dx + dy * dy + dz * dz < VISUAL_MOVEMENT_EPSILON
                    ? Math.min(visuallyStillTicks + 1, 40)
                    : 0;
        }
        if (!level().isClientSide && justBitItem() && !itemBiteQueued) {
            triggerAnim("controller", "bite");
            itemBiteQueued = true;
        } else if (!justBitItem()) {
            itemBiteQueued = false;
        }
    }

    @Override
    protected void onBiteAttack(LivingEntity target) {
        if (!level().isClientSide) triggerAnim("controller", "bite");
    }

    @Override
    protected void onBiteLanded(LivingEntity target) {
        if (level().isClientSide) return;
        if (target.isDeadOrDying()) {
            target.stopRiding();
            return;
        }
        if (canStartGrab() && getRandom().nextFloat() < 0.40F) {
            grabMob(target);
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "controller", 5, event -> {
            if (this.isDeadOrDying()) {
                return event.setAndContinue(DEATH);
            }
            if (hasActiveGrab(this.getGrabTimer(), hasLivingGrabPassenger())) {
                return PlayState.STOP;
            }
            if (!this.isInWaterOrBubble()) {
                return event.setAndContinue(BEACHED);
            }
            if (getSharkState() == SharkState.HOSTILE) {
                return event.setAndContinue(FAST_SWIM);
            }
            return event.setAndContinue(isVisuallyMoving() ? SWIM : IDLE);
        }).setAnimationSpeedHandler(e -> tfar.bensfintasticsharks.ModAnimations.swimClipSpeed(this))
                .triggerableAnim("bite", BITE)
                .triggerableAnim("death", DEATH));

        controllers.add(new AnimationController<>(this, "thrash_controller", 5, event -> {
            if (!this.isDeadOrDying() && this.isInWaterOrBubble()
                    && hasActiveGrab(this.getGrabTimer(), hasLivingGrabPassenger())) {
                return event.setAndContinue(THRASH);
            }
            return PlayState.STOP;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    protected void tickDeath() {
        ++this.deathTime;
        if (this.deathTime == 1) {
            this.triggerAnim("controller", "death");
        }
        if (this.deathTime == 30) {
            this.remove(Entity.RemovalReason.KILLED);
            this.dropExperience();
        }
    }
}
