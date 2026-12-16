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
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

public class SandtigerSharkEntityForge extends SandtigerSharkEntity implements GeoEntity {

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.sandtigershark.idle");
    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("animation.sandtigershark.swim_new");
    private static final RawAnimation FAST_SWIM = RawAnimation.begin().thenLoop("animation.sandtigershark.swim_fast_new");
    private static final RawAnimation BITE = RawAnimation.begin().then("animation.sandtigershark.bite_new", Animation.LoopType.PLAY_ONCE);
    private static final RawAnimation THRASH = RawAnimation.begin().thenLoop("animation.sandtigershark.thrash");
    private static final RawAnimation BEACHED = RawAnimation.begin().thenLoop("animation.sandtigershark.beached3");
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("animation.sandtigershark.death");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private boolean tailWhipQueued;

    public SandtigerSharkEntityForge(EntityType<SandtigerSharkEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && justEnteredCurious() && !tailWhipQueued) {
            triggerAnim("controller", "tail_whip");
            tailWhipQueued = true;
        } else if (!justEnteredCurious()) {
            tailWhipQueued = false;
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // FAST_SWIM while locked onto prey, SWIM otherwise — same pattern as the mako.
        // getSharkState() is synced entity data (getTarget() is server-only), and with
        // the post-kill hunt cooldown the state only flips at hunt start/end, so the
        // controller no longer retriggers every prey scan. BITE and DEATH are triggerables.
        controllers.add(new AnimationController<>(this, "controller", 5, event -> {
            if (!this.isInWaterOrBubble()) {
                return event.setAndContinue(BEACHED);
            }
            if (isHovering()) {
                return event.setAndContinue(IDLE);
            }
            return event.setAndContinue(getSharkState() == SharkState.HOSTILE ? FAST_SWIM : SWIM);
        })
                .setAnimationSpeedHandler(e -> tfar.bensfintasticsharks.ModAnimations.swimClipSpeed(this))
                .triggerableAnim("bite", BITE)
                .triggerableAnim("tail_whip", BITE)
                .triggerableAnim("death", DEATH));

        controllers.add(new AnimationController<>(this, "thrash_controller", 5, event -> {
            if (!this.getPassengers().isEmpty()) {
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
    protected void onBiteAttack(net.minecraft.world.entity.LivingEntity target) {
        if (!level().isClientSide) triggerAnim("controller", "bite");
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
