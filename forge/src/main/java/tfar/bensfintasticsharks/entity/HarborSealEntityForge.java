package tfar.bensfintasticsharks.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.constant.DefaultAnimations;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;
import tfar.bensfintasticsharks.ModAnimations;

public class HarborSealEntityForge extends HarborSealEntity implements GeoEntity {
    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("swim_new");
    private static final RawAnimation FAST_SWIM = RawAnimation.begin().thenLoop("swim_fast_new2");
    private static final RawAnimation GRABBED = RawAnimation.begin().thenLoop("grabbed");
    private static final RawAnimation BREACHING = RawAnimation.begin().then("breaching", Animation.LoopType.PLAY_ONCE);
    private static final RawAnimation DEATH_LAND = RawAnimation.begin().thenPlayAndHold("death");
    private static final RawAnimation DEATH_WATER = RawAnimation.begin().thenPlayAndHold("death_water");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public HarborSealEntityForge(EntityType<HarborSealEntity> $$0, Level $$1) {
        super($$0, $$1);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "controller", 5, event -> {
            if (this.isPassenger()) {
                return event.setAndContinue(GRABBED);
            }
            boolean isDead = this.dead || this.isDeadOrDying();
            boolean isFastMoving = getDeltaMovement().lengthSqr() > .01;
            boolean basking = onGround() && !isInWaterOrBubble() && !event.isMoving();
            if (basking) {
                return event.setAndContinue(ModAnimations.BASK3);
            }
            if (event.isMoving() && !isDead) {
                if (isInWaterOrBubble()) {
                    return event.setAndContinue(isFastMoving ? FAST_SWIM : SWIM);
                } else {
                    return event.setAndContinue(DefaultAnimations.WALK);
                }
            }
            return event.setAndContinue(isInWaterOrBubble() ? SWIM : ModAnimations.BASK3);
        })
                .triggerableAnim("breaching", BREACHING)
                .triggerableAnim("death", DEATH_LAND)
                .triggerableAnim("death_water", DEATH_WATER));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    protected void tickDeath() {
        ++this.deathTime;
        if (this.deathTime == 1) {
            this.triggerAnim("controller", isInWaterOrBubble() ? "death_water" : "death");
        }
        if (this.deathTime == 30) {
            this.remove(Entity.RemovalReason.KILLED);
            this.dropExperience();
        }
    }
}
