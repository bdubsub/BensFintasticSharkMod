package tfar.bensfintasticsharks.entity;

import com.mojang.datafixers.util.Pair;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.tslat.smartbrainlib.api.core.BrainActivityGroup;
import net.tslat.smartbrainlib.api.core.behaviour.FirstApplicableBehaviour;
import net.tslat.smartbrainlib.api.core.behaviour.OneRandomBehaviour;
import net.tslat.smartbrainlib.api.core.behaviour.custom.look.LookAtTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.misc.Idle;
import net.tslat.smartbrainlib.api.core.behaviour.custom.move.MoveToWalkTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.path.SetRandomSwimTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.target.SetPlayerLookTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.target.SetRandomLookTarget;
import net.tslat.smartbrainlib.api.core.sensor.ExtendedSensor;
import net.tslat.smartbrainlib.api.core.sensor.vanilla.HurtBySensor;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Shared base for the new Legacy 1.0 aquatic mobs.
 *
 * The wander brain leans heavily on {@link SetRandomSwimTarget} with a generous
 * radius and a low-weight idle slot — sea creatures should look like they're
 * exploring, not glued to a 12-block bubble. Subclasses override
 * {@link #wanderRadiusXZ()} / {@link #wanderRadiusY()} for finer tuning.
 */
public abstract class BfsAquaticEntity<T extends BfsAquaticEntity<T>> extends SmartWaterAnimal<T>
        implements PoweredVelocitySource {

    /** Platform-set jellyfish contact damage multiplier (Forge reads from config). */
    public static volatile float globalJellyfishDamageMult = 1.0f;

    /** Per-entity scale (synced). 1.0 = baseline; species pick a min/max range at spawn time. */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> DATA_BFS_SCALE =
            net.minecraft.network.syncher.SynchedEntityData.defineId(BfsAquaticEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.FLOAT);

    private int fleeCheckCooldown;
    /** Last vector supplied by the settings adapter, used to keep external impulses separate. */
    private Vec3 bfsPoweredVelocity = Vec3.ZERO;

    @Override
    public final Vec3 bfsPoweredVelocityForDiagnostics() {
        return bfsPoweredVelocity;
    }

    protected final void setBfsPoweredVelocityForDiagnostics(Vec3 poweredVelocity) {
        bfsPoweredVelocity = poweredVelocity == null ? Vec3.ZERO : poweredVelocity;
    }

    protected BfsAquaticEntity(EntityType<T> type, Level level) {
        super(type, level);
        this.moveControl = new SmoothSwimmingMoveControl(this, 85, 10, 1f / 8f, 0f, false);
        this.lookControl = new BfsAquaticLookControl(this);
    }

    /**
     * Whether this species flees from {@code apex_predator}-tagged entities. Default
     * is {@code true} for everything except sharks themselves. Override to disable
     * (e.g. for jellyfish which can't realistically flee).
     */
    protected boolean fleesFromApex() {
        return !this.getType().is(tfar.bensfintasticsharks.init.ModTags.EntityTypes.APEX_PREDATOR);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (MovementIntentOverrides.active(this) || FollowMovementOwners.suppressOrdinary(this)) return;
        if (!fleesFromApex()) return;
        if (fleeCheckCooldown-- > 0) return;
        fleeCheckCooldown = 20;
        // Find the nearest apex predator within 12 blocks and head the other way.
        var area = getBoundingBox().inflate(12.0);
        var preds = level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, area,
                e -> e.isAlive() && e.getType().is(tfar.bensfintasticsharks.init.ModTags.EntityTypes.APEX_PREDATOR)
                        && !(this instanceof OctopusCamouflageHost
                        && level() instanceof net.minecraft.server.level.ServerLevel serverLevel
                        && OctopusInkCloudRegistry.obscuresVisualRay(serverLevel, getUUID(), e.getEyePosition())));
        if (preds.isEmpty()) return;
        var pred = preds.stream()
                .min(java.util.Comparator.comparingDouble(this::distanceToSqr))
                .orElseThrow();
        // Pick a reachable water path rather than blindly projecting one vector away. The
        // old target was often behind a wall when an octopus was already near a ruin/corner;
        // re-applying it every second pinned the animal into that corner indefinitely.
        Vec3 escape = findReachableApexEscape(pred);
        if (escape != null) {
            net.tslat.smartbrainlib.util.BrainUtils.setMemory(getBrain(),
                    net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
                    new net.minecraft.world.entity.ai.memory.WalkTarget(escape, 1.4f, 1));
        }
    }

    /**
     * Finds the first reachable water destination in an away-biased fan. Directly away is
     * preferred; diagonal/side exits let a frightened animal route around a wall or corner.
     */
    @org.jetbrains.annotations.Nullable
    private Vec3 findReachableApexEscape(net.minecraft.world.entity.LivingEntity predator) {
        Vec3 rawAway = position().subtract(predator.position());
        Vec3 horizontal = new Vec3(rawAway.x, 0, rawAway.z);
        if (horizontal.lengthSqr() < 1.0e-4) {
            double angle = getRandom().nextDouble() * Math.PI * 2.0;
            horizontal = new Vec3(Math.cos(angle), 0, Math.sin(angle));
        } else {
            horizontal = horizontal.normalize();
        }
        double vertical = net.minecraft.util.Mth.clamp(rawAway.y * 0.35, -2.5, 2.5);
        double[] turns = {0, Math.PI / 4, -Math.PI / 4, Math.PI / 2, -Math.PI / 2,
                Math.PI * 3 / 4, -Math.PI * 3 / 4};
        for (double turn : turns) {
            double cos = Math.cos(turn);
            double sin = Math.sin(turn);
            Vec3 direction = new Vec3(
                    horizontal.x * cos - horizontal.z * sin,
                    0,
                    horizontal.x * sin + horizontal.z * cos);
            Vec3 candidate = position().add(direction.scale(9.0)).add(0, vertical, 0);
            net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(candidate);
            if (!level().getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) continue;
            net.minecraft.world.level.pathfinder.Path path = getNavigation().createPath(pos, 0);
            if (path != null && path.canReach()) return Vec3.atCenterOf(path.getTarget());
        }
        return null;
    }

    /** Horizontal wander radius. Override for species (e.g. nautilus is sluggish, dolphin is wide). */
    protected float wanderRadiusXZ() { return 32f; }
    /** Vertical wander radius. */
    protected float wanderRadiusY() { return 16f; }
    /** Min/max idle delay in ticks. */
    protected int idleMinTicks() { return 20; }
    protected int idleMaxTicks() { return 40; }
    /** Higher = more time wandering vs idling. Default 8:2 (80% wander). */
    protected int wanderWeight() { return 8; }
    protected int idleWeight() { return 2; }

    @Override
    protected @NotNull PathNavigation createNavigation(@NotNull Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    /** Per-species multiplier for the moveRelative acceleration. Smaller = slower. */
    protected float swimSpeedMultiplier() { return 0.18f; }
    /** Per-species multiplier for the vertical component of controlled swimming. */
    protected float verticalSwimSpeedMultiplier() { return 1.0f; }
    /** Whether vertical motion is owned by the movement pitch instead of idle buoyancy. */
    protected boolean usesPitchDrivenVerticalMovement() { return false; }
    /** Applies the species vertical multiplier to movement input while preserving X and Z. */
    protected Vec3 scaleVerticalSwimInput(Vec3 movementInput) {
        float multiplier = verticalSwimSpeedMultiplier();
        return multiplier == 1.0f
                ? movementInput
                : new Vec3(movementInput.x, movementInput.y * multiplier, movementInput.z);
    }
    /** Hard cap on horizontal velocity in blocks/tick. Catches runaway acceleration. */
    protected float maxHorizontalSpeed() { return 0.45f; }
    /** Lock the entity's visual pitch (xRot) to 0 so it doesn't tilt when swimming up/down. */
    protected boolean lockHorizontalPitch() { return false; }

    @Override
    public void setXRot(float xRot) {
        super.setXRot(lockHorizontalPitch() ? 0f : xRot);
    }

    @Override
    public void travel(@NotNull Vec3 movementInput) {
        movementInput = MovementIntentOverrides.resolve(this, movementInput);
        if (MovementIntentOverrides.active(this) || (this.isEffectiveAi() && this.isInWater())) {
            // Apply one bounded powered vector so movement attributes cannot compound into
            // runaway horizontal or vertical speed.
            Vec3 worldIntent = movementInput.yRot((float) Math.toRadians(-this.getYRot()));
            double fallbackHorizontal = this.getSpeed() * swimSpeedMultiplier() * 20.0D;
            double fallbackVertical = fallbackHorizontal * verticalSwimSpeedMultiplier();
            applyConfiguredWaterTravel(worldIntent, fallbackHorizontal, fallbackVertical,
                    this.wasTouchingWater ? 0.82D : 0.25D);
            Vec3 dm = this.getDeltaMovement();
            // Hard cap on horizontal speed so bad pathing or stacked impulses can't break it.
            double horiz = Math.sqrt(dm.x * dm.x + dm.z * dm.z);
            float cap = maxHorizontalSpeed();
            if (horiz > cap && !MovementIntentOverrides.active(this)) {
                double s = cap / horiz;
                this.setDeltaMovement(dm.x * s, dm.y, dm.z * s);
            }
            if (this.getTarget() == null && !usesPitchDrivenVerticalMovement()
                    && !MovementIntentOverrides.active(this)) {
                this.setDeltaMovement(this.getDeltaMovement().add(0.0, -0.002, 0.0));
            }
        } else {
            bfsPoweredVelocity = Vec3.ZERO;
            super.travel(movementInput);
        }
    }

    /** Applies one settings powered vector while preserving impulses from other systems. */
    protected final void applyConfiguredWaterTravel(Vec3 worldIntent, double fallbackHorizontalBps,
                                                    double fallbackVerticalBps, double friction) {
        Vec3 previous = this.getDeltaMovement();
        Vec3 external = previous.subtract(bfsPoweredVelocity);
        Vec3 powered = configuredWaterVelocity(worldIntent, fallbackHorizontalBps, fallbackVerticalBps);
        Vec3 velocity = external.add(powered);
        this.move(MoverType.SELF, velocity);
        this.setDeltaMovement(velocity.scale(friction));
        bfsPoweredVelocity = powered.scale(friction);
    }

    protected final Vec3 configuredWaterVelocity(Vec3 worldIntent, double fallbackHorizontalBps,
                                                double fallbackVerticalBps) {
        return SpeciesSettingsService.requestedVelocity(this, worldIntent,
                fallbackHorizontalBps, fallbackVerticalBps);
    }

    /** Clears the last owned travel vector for the server side movement fixture. */
    public void resetFixtureMovementState() {
        bfsPoweredVelocity = Vec3.ZERO;
    }

    @Override
    public List<? extends ExtendedSensor<? extends T>> getSensors() {
        return List.of(new HurtBySensor<>());
    }

    @Override
    public BrainActivityGroup<? extends T> getCoreTasks() {
        return BrainActivityGroup.coreTasks(
                new LookAtTarget<>(),
                new MoveToWalkTarget<>()
        );
    }

    @Override
    public BrainActivityGroup<? extends T> getIdleTasks() {
        return BrainActivityGroup.idleTasks(
                new FirstApplicableBehaviour<>(
                        new SetPlayerLookTarget<>(),
                        new SetRandomLookTarget<>()
                ),
                new OneRandomBehaviour<>(
                        Pair.of(new SetRandomSwimTarget<T>().setRadius(wanderRadiusXZ(), wanderRadiusY()), wanderWeight()),
                        Pair.of(new Idle<T>().runFor(entity -> entity.getRandom().nextInt(idleMinTicks(), idleMaxTicks() + 1)), idleWeight())
                )
        );
    }

    /**
     * BFS aquatic mobs drown when beached. Vanilla water-mob default ramps air down by 1/tick
     * and hits drown damage when air reaches -20. Mammals (seal, dolphin, orca) can surface so
     * they only drown while submerged out of air, which they handle via their own overrides.
     */
    @Override
    protected void handleAirSupply(int air) {
        if (this.isAlive() && !this.isInWaterOrBubble()) {
            this.setAirSupply(air - 1);
            if (this.getAirSupply() == -20) {
                this.setAirSupply(0);
                this.hurt(this.damageSources().drown(), 2.0F);
            }
        } else {
            this.setAirSupply(300);
        }
    }

    // ===== Per-entity scale (size variety) =====================================

    /** Override in subclass: min/max scale multiplier rolled at finalizeSpawn. Default = no variety. */
    public float bfsScaleMin() { return 1.0f; }
    public float bfsScaleMax() { return 1.0f; }

    public float getBfsScale() { return this.entityData.get(DATA_BFS_SCALE); }
    public void setBfsScale(float v) { this.entityData.set(DATA_BFS_SCALE, Math.max(0.1f, v)); }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_BFS_SCALE, 1.0f);
    }

    @Override
    public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(
            @NotNull net.minecraft.world.level.ServerLevelAccessor level,
            @NotNull net.minecraft.world.DifficultyInstance diff,
            @NotNull net.minecraft.world.entity.MobSpawnType reason,
            @org.jetbrains.annotations.Nullable net.minecraft.world.entity.SpawnGroupData data,
            @org.jetbrains.annotations.Nullable net.minecraft.nbt.CompoundTag tag) {
        float min = (float) SpeciesSettingsService.valueFor(this,
                SpeciesSettingsService.Field.SCALE_MIN, bfsScaleMin());
        float max = (float) SpeciesSettingsService.valueFor(this,
                SpeciesSettingsService.Field.SCALE_MAX, bfsScaleMax());
        min = Math.max(0.25F, Math.min(2.0F, min));
        max = Math.max(min, Math.min(2.0F, max));
        if (max > min) {
            float r = getRandom().nextFloat();
            setBfsScale(min + r * (max - min));
        } else {
            setBfsScale(min);
        }
        // QoL: a soft bubble "plop" when a player places one (spawn egg / dispenser) — satisfying
        // feedback without spamming ambient sounds on natural spawns.
        if (reason == net.minecraft.world.entity.MobSpawnType.SPAWN_EGG
                || reason == net.minecraft.world.entity.MobSpawnType.DISPENSER) {
            net.minecraft.server.level.ServerLevel sl = level.getLevel();
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE,
                    getX(), getY() + getBbHeight() * 0.5, getZ(), 12, 0.3, 0.3, 0.3, 0.02);
            sl.playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.BUBBLE_COLUMN_BUBBLE_POP,
                    net.minecraft.sounds.SoundSource.NEUTRAL, 0.6f, 1.2f);
        }
        return super.finalizeSpawn(level, diff, reason, data, tag);
    }

    @Override
    public void addAdditionalSaveData(@NotNull net.minecraft.nbt.CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("BfsScale", getBfsScale());
    }

    @Override
    public void readAdditionalSaveData(@NotNull net.minecraft.nbt.CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("BfsScale")) setBfsScale(tag.getFloat("BfsScale"));
    }

    @Override
    protected @NotNull net.minecraft.world.InteractionResult mobInteract(
            @NotNull net.minecraft.world.entity.player.Player player,
            @NotNull net.minecraft.world.InteractionHand hand) {
        net.minecraft.world.item.ItemStack held = player.getItemInHand(hand);
        if (tfar.bensfintasticsharks.item.BfsMobBucketItem.ENABLED
                && held.is(net.minecraft.world.item.Items.WATER_BUCKET) && this.isAlive()) {
            tfar.bensfintasticsharks.item.BfsMobBucketItem bucketItem =
                    tfar.bensfintasticsharks.item.BfsMobBucketItem.bucketFor(this.getType());
            if (bucketItem != null) {
                if (!this.level().isClientSide) {
                    this.playSound(net.minecraft.sounds.SoundEvents.BUCKET_FILL_FISH, 1.0F, 1.0F);
                    net.minecraft.world.item.ItemStack filled = new net.minecraft.world.item.ItemStack(bucketItem);
                    tfar.bensfintasticsharks.item.BfsMobBucketItem.saveEntityToBucket(this, filled);
                    net.minecraft.world.item.ItemStack result =
                            net.minecraft.world.item.ItemUtils.createFilledResult(held, player, filled, false);
                    player.setItemInHand(hand, result);
                    this.discard();
                }
                return net.minecraft.world.InteractionResult.sidedSuccess(this.level().isClientSide);
            }
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public @NotNull net.minecraft.world.entity.EntityDimensions getDimensions(@NotNull net.minecraft.world.entity.Pose pose) {
        net.minecraft.world.entity.EntityDimensions d = super.getDimensions(pose);
        float s = getBfsScale();
        if (Math.abs(s - 1.0f) < 0.001f) return d;
        return d.scale(s);
    }
}
