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

public class BottlenoseDolphinEntityForge extends BottlenoseDolphinEntity implements GeoEntity {

    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("animation.bottlenose_dolphin.swim");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.bottlenose_dolphin.idle");
    private static final RawAnimation SWIM_FAST = RawAnimation.begin().thenLoop("animation.bottlenose_dolphin.swim_fast");
    private static final RawAnimation BEACHED = RawAnimation.begin().thenLoop("animation.bottlenose_dolphin.beached");
    private static final RawAnimation BREACH = RawAnimation.begin().then("animation.bottlenose_dolphin.breach", Animation.LoopType.PLAY_ONCE);
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("animation.bottlenose_dolphin.death");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private boolean breachQueued;
    private int visuallyStillTicks;

    public BottlenoseDolphinEntityForge(EntityType<BottlenoseDolphinEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void tick() {
        super.tick();
        visuallyStillTicks = getDeltaMovement().lengthSqr() < 4.0e-4
                ? Math.min(visuallyStillTicks + 1, 40)
                : 0;
        if (!level().isClientSide && isBreaching() && !breachQueued) {
            triggerAnim("controller", "breach");
            breachQueued = true;
        } else if (!isBreaching()) {
            breachQueued = false;
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // SWIM_FAST remains unused in ordinary cruise. A one-second stillness debounce
        // selects the gentle idle clip without oscillating at the AI's move/stop boundary;
        // beached dolphins play the dedicated beached animation; BREACH and DEATH are triggerables.
        controllers.add(new AnimationController<>(this, "controller", 5, event -> {
            if (!this.isInWaterOrBubble() && (this.onGround() || !this.isBreaching())) {
                return event.setAndContinue(BEACHED);
            }
            if (visuallyStillTicks >= 20) {
                return event.setAndContinue(IDLE);
            }
            return event.setAndContinue(SWIM);
        })
                .triggerableAnim("breach", BREACH)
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
