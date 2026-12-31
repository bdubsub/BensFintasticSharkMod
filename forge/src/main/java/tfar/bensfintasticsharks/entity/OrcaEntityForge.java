package tfar.bensfintasticsharks.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

public class OrcaEntityForge extends OrcaEntity implements GeoEntity {

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("swim");
    private static final RawAnimation SWIM_FAST = RawAnimation.begin().thenLoop("swim_fast");
    private static final RawAnimation BEACHED = RawAnimation.begin().thenLoop("beached3");
    private static final RawAnimation BREACH = RawAnimation.begin().then("breach_new", Animation.LoopType.PLAY_ONCE);
    private static final RawAnimation BITE = RawAnimation.begin().then("bite_right", Animation.LoopType.PLAY_ONCE);
    private static final RawAnimation THRASH = RawAnimation.begin().thenLoop("thrash");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private boolean breachQueued;
    private int visuallyStillTicks;

    public OrcaEntityForge(EntityType<OrcaEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void tick() {
        super.tick();
        visuallyStillTicks = getDeltaMovement().lengthSqr() < 4.0e-4
                ? Math.min(visuallyStillTicks + 1, 40)
                : 0;
        boolean canAnimateBreach = isBreaching() && (isInWaterOrBubble() || !onGround());
        if (!level().isClientSide && canAnimateBreach && !breachQueued) {
            triggerAnim("controller", "breach");
            breachQueued = true;
        } else if (!canAnimateBreach) {
            breachQueued = false;
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "controller", 5, event -> {
            if (!this.isInWaterOrBubble() && (this.onGround() || !this.isBreaching())) {
                if (event.getController().isPlayingTriggeredAnimation()) {
                    return PlayState.STOP;
                }
                return event.setAndContinue(BEACHED);
            }
            if (event.getController().isPlayingTriggeredAnimation()) {
                return PlayState.CONTINUE;
            }
            if (visuallyStillTicks >= 20) {
                return event.setAndContinue(IDLE);
            }
            if (getDeltaMovement().lengthSqr() > 0.04) {
                return event.setAndContinue(SWIM_FAST);
            }
            return event.setAndContinue(SWIM);
        })
                .receiveTriggeredAnimations()
                .triggerableAnim("breach", BREACH)
                .triggerableAnim("bite", BITE)
                .triggerableAnim("thrash", THRASH));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
