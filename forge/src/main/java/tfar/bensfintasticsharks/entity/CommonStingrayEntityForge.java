package tfar.bensfintasticsharks.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

public class CommonStingrayEntityForge extends CommonStingrayEntity implements GeoEntity {
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.common_stingray.idle2");
    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("animation.common_stingray.swim_new");
    private static final RawAnimation SWIM_FAST = RawAnimation.begin().thenLoop("animation.common_stingray.swim_fast");
    private static final RawAnimation GRABBED = RawAnimation.begin().thenLoop("animation.common_stingray.grabbed");
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("animation.common_stingray.death2");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public CommonStingrayEntityForge(EntityType<CommonStingrayEntity> $$0, Level $$1) {
        super($$0, $$1);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "idle_controller", 5, event -> {
            if (this.isPassenger()) {
                return event.setAndContinue(GRABBED);
            }
            boolean isDead = this.dead || this.getHealth() < 0.01 || this.isDeadOrDying();
            boolean isBeached = onGround() && !isInWaterOrBubble();
            if (isBeached || isDead) {
                return event.setAndContinue(IDLE);
            }
            if (event.isMoving() && !this.swinging) {
                if (this.getDeltaMovement().lengthSqr() > 0.02) {
                    return event.setAndContinue(SWIM_FAST);
                }
                return event.setAndContinue(SWIM);
            }
            return event.setAndContinue(IDLE);
        })
                .triggerableAnim("death", DEATH));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    protected void tickDeath() {
        ++this.deathTime;
        if (this.deathTime == 1) {
            this.triggerAnim("idle_controller", "death");
        }
        if (this.deathTime == 30) {
            this.remove(Entity.RemovalReason.KILLED);
            this.dropExperience();
        }
    }
}
