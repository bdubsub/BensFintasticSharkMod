package tfar.bensfintasticsharks.entity;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.random.SimpleWeightedRandomList;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.tslat.smartbrainlib.util.BrainUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tfar.bensfintasticsharks.BensFintasticSharks;

import java.util.Comparator;
import java.util.List;
import java.util.function.IntFunction;

public class TigerSharkEntity extends AbstractSharkEntity<TigerSharkEntity>
        implements BfsVariantHolder, SharkGrabber {

    private static final EntityDataAccessor<Integer> DATA_VARIANT =
            SynchedEntityData.defineId(TigerSharkEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_GRAB_TIMER =
            SynchedEntityData.defineId(TigerSharkEntity.class, EntityDataSerializers.INT);

    private static final SharkParams PARAMS = new SharkParams(
            /* detectionRadius      */ 26.0f,
            /* bloodDetectionRadius */ 36.0f,
            /* aggressionLevel      */ 60,
            /* aggroSpeedMult       */ 1.05f,
            /* disengageDistance    */ 64.0f,
            /* disengageTimeoutTicks*/ 300,
            /* biteCooldownTicks    */ 28,
            /* biteDamage           */ 4.0f
    );

    private int itemScanCooldown;
    private ItemEntity investigatedItem;
    private ItemEntity recentlyInvestigatedItem;
    private Vec3 investigatedApproachPoint;
    private int investigationTicks;
    private int approachRefreshCooldown;
    private int recentItemCooldown;
    private int biteFlash;
    private int postGrabCooldown;

    protected TigerSharkEntity(EntityType<TigerSharkEntity> type, Level level) {
        super(type, level, PARAMS);
    }

    public static AttributeSupplier.Builder createAttributes() {
        // Bug 10: tiger sharks are large, fast cruising apex predators — bump MOVEMENT_SPEED
        // from 1.0 to 1.2 (parity with the Great White / Common Thresher tier) so they no
        // longer lag behind the other big sharks while wandering.
        return createSharkAttributes(130, 1.2, 4);
    }

    @Override
    protected float upwardPitchLimitDegrees() { return AquaticMovement.TIGER_UPWARD_PITCH_LIMIT; }

    @Override
    protected float downwardPitchLimitDegrees() { return AquaticMovement.TIGER_DOWNWARD_PITCH_LIMIT; }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_VARIANT, 0);
        this.entityData.define(DATA_GRAB_TIMER, 0);
    }

    /** Bug 5: true when name-tagged "Sandy" — the vanilla jeb_/Toast-style easter egg. */
    public boolean isSandy() {
        return hasCustomName() && getCustomName().getString().equals("Sandy");
    }

    public Variant getVariant() {
        // A "Sandy"-named tiger shark displays variant 4 (the sandy skin) while named, and
        // reverts to its natural stored variant if renamed. Overriding the getter (rather than
        // mutating DATA_VARIANT) matches vanilla jeb_/Toast: no tick churn, auto-revert.
        if (isSandy()) return Variant.SANDY;
        return Variant.byId(this.entityData.get(DATA_VARIANT));
    }
    public void setVariant(Variant v) { this.entityData.set(DATA_VARIANT, v.getId()); }

    @Override
    public int bfsVariantCount() { return Variant.values().length; }
    @Override
    public void setBfsVariantId(int id) {
        int n = bfsVariantCount();
        setVariant(Variant.byId(((id % n) + n) % n));
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setVariant(Variant.byId(tag.getInt("Variant")));
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        // Persist the raw stored variant, NOT getVariant() — otherwise a "Sandy"-named shark
        // would save Variant=3 and keep the sandy skin after the name is removed.
        tag.putInt("Variant", this.entityData.get(DATA_VARIANT));
    }

    @Override
    public SpawnGroupData finalizeSpawn(@NotNull ServerLevelAccessor level, @NotNull DifficultyInstance diff,
                                        @NotNull MobSpawnType reason, @Nullable SpawnGroupData data,
                                        @Nullable CompoundTag tag) {
        this.setVariant(Variant.getSpawnVariant(level.getRandom()));
        return super.finalizeSpawn(level, diff, reason, data, tag);
    }

    public boolean justBitItem() { return biteFlash > 0; }

    @Override
    // Keep random idle targets within a normally navigable ocean pocket. A 64 block
    // search regularly selected a target outside a small loaded water volume, leaving
    // the shark with no path and making it appear stationary until the next roll.
    protected float wanderRadiusXZ() { return 32f; }
    @Override
    protected float wanderRadiusY() { return 8f; }
    @Override
    protected int wanderWeight() { return 9; }
    @Override
    protected int idleWeight() { return 1; }
    @Override
    protected int idleMinTicks() { return 25; }
    @Override
    protected int idleMaxTicks() { return 50; }

    @Override
    protected void onSharkTick() {
        if (MovementIntentOverrides.active(this) || FollowMovementOwners.suppressOrdinary(this)) return;
        if (getGrabTimer() > 0) {
            if (!level().isClientSide) {
                if (investigatedItem != null) {
                    stopInvestigatingItem(false);
                }
                setTarget(null);
                getNavigation().stop();
            }
            return;
        }
        if (postGrabCooldown > 0 && !isFleeing()) {
            postGrabCooldown--;
            if (!level().isClientSide) {
                setTarget(null);
            }
            return;
        }
        super.onSharkTick();
        if (level().isClientSide) return;
        if (biteFlash > 0) biteFlash--;
        if (recentItemCooldown > 0 && --recentItemCooldown == 0) {
            recentlyInvestigatedItem = null;
        }
        // 0.20 — don't investigate/steer toward dropped items while fleeing a bigger shark.
        if (isFleeing()) {
            if (investigatedItem != null) {
                stopInvestigatingItem(false);
            }
            return;
        }

        // Live prey always wins over curiosity. Keeping an old item waypoint here let this
        // hook fight the shared pursuit waypoint every tick, producing alternating loops.
        if (getTarget() != null) {
            if (investigatedItem != null) {
                stopInvestigatingItem(false);
            }
            return;
        }

        if (investigatedItem != null) {
            if (!investigatedItem.isAlive() || !isCuriosityItemInWater(investigatedItem)) {
                stopInvestigatingItem(true);
            } else if (--investigationTicks <= 0) {
                stopInvestigatingItem(true);
            } else if (investigationTicks < 190 && getNavigation().isDone()
                    && distanceToSqr(investigatedApproachPoint) >= 5.0625) {
                // A reachable intercept should keep a path active until the shark arrives.
                // If navigation has finished while the shark is still outside bite distance,
                // treat that as a failed path instead of waiting out the curiosity timeout.
                stopInvestigatingItem(true);
            } else if (distanceToSqr(investigatedApproachPoint) < 5.0625) {
                this.swing(this.getUsedItemHand());
                biteFlash = 8;
                stopInvestigatingItem(true);
                setStateTimer(60);
            } else {
                if (approachRefreshCooldown > 0) approachRefreshCooldown--;
                if (approachRefreshCooldown == 0 && itemMovedAwayFromApproach()) {
                    investigatedApproachPoint = createItemApproachPoint(investigatedItem);
                    approachRefreshCooldown = 20;
                }
            }
            if (investigatedItem != null && (tickCount + getId()) % 10 == 0) {
                BrainUtils.setMemory(getBrain(), MemoryModuleType.WALK_TARGET,
                        new WalkTarget(investigatedApproachPoint, 0.75f, 2));
            }
        }

        if (itemScanCooldown > 0) {
            itemScanCooldown--;
            return;
        }
        if (getSharkState() != SharkState.IDLE && getSharkState() != SharkState.CURIOUS) return;
        if (getTarget() != null) return;
        if (investigatedItem != null) return;

        AABB area = getBoundingBox().inflate(12.0);
        List<ItemEntity> items = level().getEntitiesOfClass(ItemEntity.class, area,
                item -> isCuriosityItemInWater(item)
                        && item.getItem().isEdible()
                        && item != recentlyInvestigatedItem
                        && isReachableItem(item));
        if (items.isEmpty()) {
            itemScanCooldown = 100;
            return;
        }
        ItemEntity closest = items.stream()
                .min(Comparator.comparingDouble(this::distanceToSqr))
                .orElseThrow();
        investigatedItem = closest;
        investigatedApproachPoint = createItemApproachPoint(closest);
        investigationTicks = 200;
        approachRefreshCooldown = 20;
        BrainUtils.setMemory(getBrain(), MemoryModuleType.WALK_TARGET,
                new WalkTarget(investigatedApproachPoint, 0.75f, 2));
        setSharkState(SharkState.CURIOUS);
        setStateTimer(200);
        itemScanCooldown = 200;
    }

    private Vec3 createItemApproachPoint(ItemEntity item) {
        double depth = Math.max(0.5, getBbHeight() * 0.4);
        return new Vec3(item.getX(), item.getY() - depth, item.getZ());
    }

    private boolean isReachableItem(ItemEntity item) {
        Vec3 approach = createItemApproachPoint(item);
        net.minecraft.core.BlockPos approachPos = net.minecraft.core.BlockPos.containing(approach);
        if (!level().getFluidState(approachPos).is(net.minecraft.tags.FluidTags.WATER)) return false;
        Path path = getNavigation().createPath(approachPos, 0);
        if (path != null && path.canReach()) return true;
        // Path creation can briefly report an incomplete endpoint while a fixture's water
        // blocks are settling. Preserve the reachability guard with a bounded swept fallback so
        // a clear open water line remains eligible, while a solid wall still rejects the item.
        Vec3 displacement = approach.subtract(position());
        int samples = Math.min(48, (int) Math.ceil(displacement.length() * 2.0));
        for (int i = 0; i <= samples; i++) {
            Vec3 offset = displacement.scale(i / (double) Math.max(1, samples));
            AABB sample = getBoundingBox().move(offset);
            if (!level().noCollision(this, sample)
                    || !level().getFluidState(BlockPos.containing(sample.getCenter())).is(FluidTags.WATER)) {
                return false;
            }
        }
        return true;
    }

    private boolean isCuriosityItemInWater(ItemEntity item) {
        if (item.isInWater()) return true;
        BlockPos itemPos = BlockPos.containing(item.position());
        if (level().getFluidState(itemPos).is(FluidTags.WATER)) return true;
        // A dropped item can bob just above the source block while its hitbox is still part of
        // the water fixture. Keep that surface case eligible, but bound the grace to two blocks
        // so an item that genuinely left the ocean still clears curiosity.
        return level().getFluidState(itemPos.below()).is(FluidTags.WATER)
                || level().getFluidState(itemPos.below(2)).is(FluidTags.WATER);
    }

    private boolean itemMovedAwayFromApproach() {
        if (investigatedApproachPoint == null) return true;
        double depth = Math.max(0.5, getBbHeight() * 0.4);
        Vec3 expectedItemPosition = investigatedApproachPoint.add(0, depth, 0);
        return investigatedItem.position().distanceToSqr(expectedItemPosition) > 4.0;
    }

    private void stopInvestigatingItem(boolean rememberItem) {
        if (rememberItem && investigatedItem != null) {
            recentlyInvestigatedItem = investigatedItem;
            recentItemCooldown = 600;
            // Keep the scan gate closed for the same bounded memory window. The item identity
            // filter protects the original entity, while this gate also prevents an immediate
            // reacquisition if a replacement stack appears in the same fixture or world cell.
            itemScanCooldown = Math.max(itemScanCooldown, recentItemCooldown);
        }
        investigatedItem = null;
        investigatedApproachPoint = null;
        investigationTicks = 0;
        approachRefreshCooldown = 0;
        BrainUtils.clearMemory(getBrain(), MemoryModuleType.WALK_TARGET);
        getNavigation().stop();
        if (getTarget() == null) {
            setSharkState(SharkState.IDLE);
        }
    }

    public enum Variant implements StringRepresentable {
        DEFAULT_1(0, "default_1"),
        DEFAULT_2(1, "default_2"),
        DEFAULT_3(2, "default_3"),
        SANDY(3,     "sandy");

        private static final IntFunction<Variant> BY_ID = ByIdMap.continuous(Variant::getId, values(), ByIdMap.OutOfBoundsStrategy.ZERO);
        public static final Codec<Variant> CODEC = StringRepresentable.fromEnum(Variant::values);

        // Sandy is the rare variant.
        private static final SimpleWeightedRandomList<Variant> NATURAL_VARIANTS = SimpleWeightedRandomList.<Variant>builder()
                .add(DEFAULT_1, 33).add(DEFAULT_2, 33).add(DEFAULT_3, 33).add(SANDY, 6).build();

        private final int id;
        private final String name;
        Variant(int id, String name) { this.id = id; this.name = name; }
        public int getId() { return id; }
        public String getName() { return name; }
        @Override public @NotNull String getSerializedName() { return name; }
        public static Variant byId(int id) { return BY_ID.apply(id); }
        public static Variant getSpawnVariant(RandomSource random) { return NATURAL_VARIANTS.getRandomValue(random).orElseThrow(); }
    }

    @Override public float bfsScaleMin() { return 0.85f; }
    @Override public float bfsScaleMax() { return 1.0f; }

    public boolean canStartGrab() {
        return getGrabTimer() <= 0 && postGrabCooldown <= 0 && getPassengers().isEmpty() && isInWaterOrBubble();
    }

    public void grabMob(LivingEntity target) {
        if (target == null || !target.isAlive() || target.isPassenger() || !this.isInWaterOrBubble()) return;
        if (!target.startRiding(this, true)) return;
        this.setTarget(null);
        setSharkState(SharkState.IDLE);
        getNavigation().stop();
        if (target instanceof ServerPlayer serverPlayer) {
            serverPlayer.connection.send(new ClientboundSetPassengersPacket(this));
        }
        setGrabTimer(BensFintasticSharks.GRAB_TIMER);
        postGrabCooldown = 20;
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction moveFunction) {
        Vec3 look = getLookAngle();
        float distance = Math.max(1.35F, getBbWidth() * 0.72F);
        int elapsed = BensFintasticSharks.GRAB_TIMER - getGrabTimer();
        float angle = 32.0F * Mth.sin(elapsed * 0.62831855F);
        double sin = Mth.sin(angle * Mth.DEG_TO_RAD);
        double cos = Mth.cos(angle * Mth.DEG_TO_RAD);
        double offsetX = distance * (look.x * cos - look.z * sin);
        double offsetZ = distance * (look.x * sin + look.z * cos);
        double y = getY() + getBbHeight() * 0.5D - passenger.getBbHeight() * 0.5D;
        moveFunction.accept(passenger, getX() + offsetX, y, getZ() + offsetZ);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (postGrabCooldown > 0 && isFleeing()) {
            postGrabCooldown = 0;
        }
        int timer = getGrabTimer();
        if (timer <= 0) return;
        int next = timer - 1;
        boolean livingPassenger = getPassengers().stream()
                .anyMatch(passenger -> passenger instanceof LivingEntity living && living.isAlive());
        boolean release = next <= 0 || !isAlive() || !isInWaterOrBubble() || !livingPassenger;
        if (!release && next % 10 == 0) {
            for (Entity passenger : getPassengers()) {
                if (passenger instanceof LivingEntity living && living.isAlive()) {
                    living.hurt(this.damageSources().mobAttack(this), 2.0F);
                }
            }
        }
        if (release) {
            releaseGrabPassengers();
        } else {
            setGrabTimer(next);
        }
    }

    private void setGrabTimer(int timer) {
        entityData.set(DATA_GRAB_TIMER, Math.max(0, timer));
    }

    @Override
    public int getGrabTimer() {
        return entityData.get(DATA_GRAB_TIMER);
    }

    @Override
    public void releaseGrabPassengers() {
        setGrabTimer(0);
        List<Entity> passengers = List.copyOf(getPassengers());
        ejectPassengers();
        for (Entity passenger : passengers) {
            if (passenger instanceof ServerPlayer serverPlayer) {
                serverPlayer.connection.send(new ClientboundSetPassengersPacket(this));
            }
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        releaseGrabPassengers();
        super.remove(reason);
    }

    @Override protected int biteImpactDelayTicks() {
        return TigerBiteTiming.impactDelayTicks();
    }

    @Override
    protected net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> preyTag() {
        return tfar.bensfintasticsharks.init.ModTags.EntityTypes.TIGER_SHARK_PREY;
    }
}
