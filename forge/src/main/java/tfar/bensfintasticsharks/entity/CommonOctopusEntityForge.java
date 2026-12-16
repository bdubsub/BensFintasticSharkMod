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

public class CommonOctopusEntityForge extends CommonOctopusEntity implements GeoEntity {

    private static final RawAnimation IDLE_GROUND = RawAnimation.begin().thenLoop("animation.common_octopus.idle_on_ground");
    private static final RawAnimation CRAWL_FLOOR = RawAnimation.begin().thenLoop("animation.common_octopus.crawl_sea_floor");
    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("animation.common_octopus.swim_new");
    private static final RawAnimation SWIM_FAST = RawAnimation.begin().thenLoop("animation.common_octopus.swim_fast_new");
    private static final RawAnimation BEACHED = RawAnimation.begin().thenLoop("animation.common_octopus.beached");
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("animation.common_octopus.death");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public CommonOctopusEntityForge(EntityType<CommonOctopusEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "controller", 5, event -> {
            if (!this.isInWaterOrBubble()) {
                return event.setAndContinue(BEACHED);
            }
            if (this.isHiding()) {
                return event.setAndContinue(IDLE_GROUND);
            }
            if (this.isJetting()) {
                return event.setAndContinue(SWIM_FAST);
            }
            if (this.onGround() && this.getDeltaMovement().horizontalDistanceSqr() > 4.0e-4) {
                return event.setAndContinue(CRAWL_FLOOR);
            }
            return event.setAndContinue(SWIM);
        }).triggerableAnim("death", DEATH));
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
