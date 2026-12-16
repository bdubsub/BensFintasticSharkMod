package tfar.bensfintasticsharks.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

public class GiantMorayEelEntityForge extends GiantMorayEelEntity implements GeoEntity {

    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("animation.giant_moray_eel.swim");
    private static final RawAnimation SWIM_FAST = RawAnimation.begin().thenLoop("animation.giant_moray_eel.swim_fast");
    private static final RawAnimation BITE = RawAnimation.begin().then("animation.giant_moray_eel.bite", Animation.LoopType.PLAY_ONCE);
    private static final RawAnimation BEACHED = RawAnimation.begin().thenLoop("animation.giant_moray_eel.beached3");
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("animation.giant_moray_eel.death");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private boolean lungeQueued;

    public GiantMorayEelEntityForge(EntityType<GiantMorayEelEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && isLunging() && !lungeQueued) {
            triggerAnim("controller", "bite");
            lungeQueued = true;
        } else if (!isLunging()) {
            lungeQueued = false;
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // Keep one stable in-water swim clip; the old SWIM/SWIM_FAST threshold-toggle
        // flickered near the cruise boundary. Out of water uses the updated beached3
        // pose. BITE and DEATH are triggerables.
        controllers.add(new AnimationController<>(this, "controller", 5, event ->
                event.setAndContinue(isInWaterOrBubble() ? SWIM : BEACHED)
        )
                .triggerableAnim("bite", BITE)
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
            this.triggerAnim("controller", "death");
        }
        if (this.deathTime == 30) {
            this.remove(Entity.RemovalReason.KILLED);
            this.dropExperience();
        }
    }
}
