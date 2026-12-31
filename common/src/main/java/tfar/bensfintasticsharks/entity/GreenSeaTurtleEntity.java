package tfar.bensfintasticsharks.entity;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.Holder;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.tslat.smartbrainlib.api.core.BrainActivityGroup;
import net.tslat.smartbrainlib.api.core.behaviour.FirstApplicableBehaviour;
import net.tslat.smartbrainlib.api.core.behaviour.OneRandomBehaviour;
import net.tslat.smartbrainlib.api.core.behaviour.custom.misc.Idle;
import net.tslat.smartbrainlib.api.core.behaviour.custom.path.SetRandomSwimTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.path.SetRandomWalkTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.target.SetPlayerLookTarget;
import net.tslat.smartbrainlib.api.core.behaviour.custom.target.SetRandomLookTarget;
import org.jetbrains.annotations.NotNull;

public class GreenSeaTurtleEntity extends BfsAquaticEntity<GreenSeaTurtleEntity> implements BfsVariantHolder {

    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> DATA_VARIANT =
            net.minecraft.network.syncher.SynchedEntityData.defineId(GreenSeaTurtleEntity.class, net.minecraft.network.syncher.EntityDataSerializers.INT);

    private long lastEggLayDay = -1;
    private int layingTicks;
    private int basksTicks;
    private int basksCheckTimer;

    protected GreenSeaTurtleEntity(EntityType<GreenSeaTurtleEntity> type, Level level) {
        super(type, level);
        this.moveControl = new SmoothSwimmingMoveControl(this, 85, 10, 1f / 8f, 0.16f, false);
        this.setMaxUpStep(1);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_VARIANT, 0);
    }

    public Variant getVariant() { return Variant.byId(this.entityData.get(DATA_VARIANT)); }
    public void setVariant(Variant v) { this.entityData.set(DATA_VARIANT, v.getId()); }

    @Override
    public int bfsVariantCount() { return Variant.values().length; }
    @Override
    public void setBfsVariantId(int id) {
        int n = bfsVariantCount();
        setVariant(Variant.byId(((id % n) + n) % n));
    }

    @Override
    public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(@org.jetbrains.annotations.NotNull net.minecraft.world.level.ServerLevelAccessor level,
                                                                   @org.jetbrains.annotations.NotNull net.minecraft.world.DifficultyInstance diff,
                                                                   @org.jetbrains.annotations.NotNull net.minecraft.world.entity.MobSpawnType reason,
                                                                   @org.jetbrains.annotations.Nullable net.minecraft.world.entity.SpawnGroupData data,
                                                                   @org.jetbrains.annotations.Nullable net.minecraft.nbt.CompoundTag tag) {
        this.setVariant(Variant.getSpawnVariant(level.getRandom()));
        return super.finalizeSpawn(level, diff, reason, data, tag);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40)
                .add(Attributes.MOVEMENT_SPEED, 0.8F);
    }

    @Override
    protected float wanderRadiusXZ() { return 40f; }
    @Override
    protected float wanderRadiusY() { return 12f; }
    @Override
    protected int wanderWeight() { return 8; }
    @Override
    protected int idleWeight() { return 2; }

    @Override
    protected @NotNull PathNavigation createNavigation(@NotNull Level level) {
        return new AmphibiousPathNavigation(this, level);
    }

    @Override
    public BrainActivityGroup<? extends GreenSeaTurtleEntity> getIdleTasks() {
        return BrainActivityGroup.idleTasks(
                new FirstApplicableBehaviour<>(
                        new SetPlayerLookTarget<>(),
                        new SetRandomLookTarget<>()
                ),
                new OneRandomBehaviour<>(
                        Pair.of(new SetRandomSwimTarget<GreenSeaTurtleEntity>().setRadius(wanderRadiusXZ(), wanderRadiusY()), wanderWeight()),
                        Pair.of(new SetRandomWalkTarget<GreenSeaTurtleEntity>().setRadius(10, 4), 4),
                        Pair.of(new Idle<GreenSeaTurtleEntity>().runFor(entity -> entity.getRandom().nextInt(idleMinTicks(), idleMaxTicks() + 1)), idleWeight())
                )
        );
    }

    @Override
    public void travel(@NotNull Vec3 movementInput) {
        movementInput = MovementIntentOverrides.resolve(this, movementInput);
        if (this.isControlledByLocalInstance() && this.isInWater()) {
            // Slower than the previous tuning — turtles are leisurely swimmers, not torpedoes.
            // moveRelative scaled by 0.35x of base speed; friction at 0.82 so velocity bleeds
            // off naturally instead of accumulating into a runaway sprint.
            Vec3 worldIntent = movementInput.yRot((float) Math.toRadians(-this.getYRot()));
            applyConfiguredWaterTravel(worldIntent, this.getSpeed() * 0.35D * 20.0D,
                    this.getSpeed() * 0.35D * 20.0D, 0.82D);
            // Hard horizontal cap so stacked impulses can't break the slowdown.
            Vec3 dm = this.getDeltaMovement();
            double horiz = Math.sqrt(dm.x * dm.x + dm.z * dm.z);
            double cap = 0.18;
            if (horiz > cap && !MovementIntentOverrides.active(this)) {
                double scl = cap / horiz;
                this.setDeltaMovement(dm.x * scl, dm.y, dm.z * scl);
            }
        } else {
            super.travel(movementInput);
        }
    }

    /** Turtles breathe air. They never drown — on land or in water. */
    @Override
    protected void handleAirSupply(int air) {
        this.setAirSupply(300);
    }

    /** Sea turtles can walk on land (and crawl animation drives it via SBL move target). */
    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.lastEggLayDay = tag.getLong("LastEggLayDay");
        setVariant(Variant.byId(tag.getInt("Variant")));
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putLong("LastEggLayDay", lastEggLayDay);
        tag.putInt("Variant", getVariant().getId());
    }

    @Override
    public void tick() {
        super.tick();
        // Egg-laying behaviour intentionally disabled — feedback was that a beached
        // turtle dropping eggs felt unintentional. Use vanilla turtles for breeding;
        // BFS turtles are a wild encounter species only.

        // Land wander: when out of water and grounded, occasionally pick a random
        // nearby block to crawl to so the crawl animation has something to drive it.
        if (level().isClientSide) return;
        if (this.isInWater()) return;
        if (!this.onGround() || isBasking()) return;
        if (this.tickCount % 40 != ((this.getId() & 0x1F) % 40)) return;
        if (!getNavigation().isDone() || net.tslat.smartbrainlib.util.BrainUtils.hasMemory(getBrain(),
                net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET)) return;
        // Pick a walkable land surface target 4-10 blocks away.
        for (int attempt = 0; attempt < 6; attempt++) {
            double angle = getRandom().nextFloat() * Math.PI * 2;
            double dist = 4 + getRandom().nextFloat() * 6;
            int tx = net.minecraft.util.Mth.floor(getX() + Math.cos(angle) * dist);
            int tz = net.minecraft.util.Mth.floor(getZ() + Math.sin(angle) * dist);
            BlockPos ground = findWalkableLandPos(tx, blockPosition().getY(), tz);
            if (ground != null) {
                Vec3 target = Vec3.atBottomCenterOf(ground);
                net.tslat.smartbrainlib.util.BrainUtils.setMemory(getBrain(),
                        net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
                        new net.minecraft.world.entity.ai.memory.WalkTarget(target, 0.85f, 1));
                getNavigation().moveTo(target.x, target.y, target.z, 0.85D);
                break;
            }
        }
    }

    @org.jetbrains.annotations.Nullable
    private BlockPos findWalkableLandPos(int x, int baseY, int z) {
        for (int dy = 2; dy >= -3; dy--) {
            BlockPos candidate = new BlockPos(x, baseY + dy, z);
            BlockState state = level().getBlockState(candidate);
            BlockState below = level().getBlockState(candidate.below());
            if (state.getCollisionShape(level(), candidate).isEmpty()
                    && level().getFluidState(candidate).isEmpty()
                    && !below.getCollisionShape(level(), candidate.below()).isEmpty()) {
                return candidate;
            }
        }
        return null;
    }

    private boolean isOnBeachSand(ServerLevel sl) {
        Holder<Biome> biome = sl.getBiome(blockPosition());
        if (!(biome.is(Biomes.BEACH) || biome.is(Biomes.SNOWY_BEACH))) return false;
        BlockState below = sl.getBlockState(blockPosition().below());
        return below.is(BlockTags.SAND);
    }

    public boolean isLayingEggs() {
        return layingTicks > 0;
    }

    public boolean isBasking() {
        return basksTicks > 0;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) return;
        if (MovementIntentOverrides.active(this)) return;
        boolean activelyCrawlingOnLand = !this.isInWater() && (!this.getNavigation().isDone()
                || net.tslat.smartbrainlib.util.BrainUtils.hasMemory(getBrain(),
                net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET));
        if (activelyCrawlingOnLand) {
            basksTicks = 0;
            return;
        }
        if (basksTicks > 0) {
            basksTicks--;
            setDeltaMovement(getDeltaMovement().scale(0.5));
        }
        if (basksCheckTimer-- <= 0) {
            basksCheckTimer = 400;
            // 30% chance per 20s to rest 60-200t (3-10s).
            if (basksTicks == 0 && layingTicks == 0 && getRandom().nextFloat() < 0.3f) {
                basksTicks = 60 + getRandom().nextInt(141);
            }
        }
    }

    public enum Variant implements net.minecraft.util.StringRepresentable {
        DEFAULT_1(0, "default_1"),
        DEFAULT_2(1, "default_2"),
        DEFAULT_3(2, "default_3");

        private static final java.util.function.IntFunction<Variant> BY_ID = net.minecraft.util.ByIdMap.continuous(Variant::getId, values(), net.minecraft.util.ByIdMap.OutOfBoundsStrategy.ZERO);
        public static final com.mojang.serialization.Codec<Variant> CODEC = net.minecraft.util.StringRepresentable.fromEnum(Variant::values);

        private static final net.minecraft.util.random.SimpleWeightedRandomList<Variant> NATURAL_VARIANTS =
                net.minecraft.util.random.SimpleWeightedRandomList.<Variant>builder()
                        .add(DEFAULT_1, 1).add(DEFAULT_2, 1).add(DEFAULT_3, 1).build();

        private final int id;
        private final String name;
        Variant(int id, String name) { this.id = id; this.name = name; }
        public int getId() { return id; }
        public String getName() { return name; }
        @Override public @org.jetbrains.annotations.NotNull String getSerializedName() { return name; }
        public static Variant byId(int id) { return BY_ID.apply(id); }
        public static Variant getSpawnVariant(net.minecraft.util.RandomSource random) { return NATURAL_VARIANTS.getRandomValue(random).orElseThrow(); }
    }

    @Override public float bfsScaleMin() { return 0.85f; }
    @Override public float bfsScaleMax() { return 1.15f; }
}
