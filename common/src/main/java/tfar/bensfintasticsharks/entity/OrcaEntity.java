package tfar.bensfintasticsharks.entity;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.IntFunction;

public class OrcaEntity extends BfsAquaticEntity<OrcaEntity> implements BfsVariantHolder {

    private static final EntityDataAccessor<Integer> DATA_VARIANT =
            SynchedEntityData.defineId(OrcaEntity.class, EntityDataSerializers.INT);

    private int airTicks;
    private int breachTicks;

    protected OrcaEntity(EntityType<OrcaEntity> type, Level level) {
        super(type, level);
        this.airTicks = 600 + level.getRandom().nextInt(601);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_VARIANT, Variant.MALE.getId());
    }

    public Variant getVariant() {
        return Variant.byId(this.entityData.get(DATA_VARIANT));
    }

    public void setVariant(Variant variant) {
        this.entityData.set(DATA_VARIANT, variant.getId());
    }

    public boolean isFemale() {
        return getVariant() == Variant.FEMALE;
    }

    @Override
    public int bfsVariantCount() {
        return Variant.values().length;
    }

    @Override
    public void setBfsVariantId(int id) {
        int n = bfsVariantCount();
        setVariant(Variant.byId(((id % n) + n) % n));
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Variant")) {
            setVariant(Variant.byId(tag.getInt("Variant")));
        }
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Variant", getVariant().getId());
    }

    @Override
    public SpawnGroupData finalizeSpawn(@NotNull ServerLevelAccessor level, @NotNull DifficultyInstance diff,
                                        @NotNull MobSpawnType reason, @Nullable SpawnGroupData data,
                                        @Nullable CompoundTag tag) {
        this.setVariant(Variant.getSpawnVariant(level.getRandom()));
        return super.finalizeSpawn(level, diff, reason, data, tag);
    }

    public enum Variant implements StringRepresentable {
        MALE(0, "male"),
        FEMALE(1, "female");

        private static final IntFunction<Variant> BY_ID =
                ByIdMap.continuous(Variant::getId, values(), ByIdMap.OutOfBoundsStrategy.ZERO);
        public static final Codec<Variant> CODEC = StringRepresentable.fromEnum(Variant::values);

        private final int id;
        private final String name;

        Variant(int id, String name) {
            this.id = id;
            this.name = name;
        }

        public int getId() {
            return id;
        }

        @Override
        public @NotNull String getSerializedName() {
            return name;
        }

        public static Variant byId(int id) {
            return BY_ID.apply(id);
        }

        public static Variant getSpawnVariant(RandomSource random) {
            return random.nextBoolean() ? FEMALE : MALE;
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 130)
                .add(Attributes.MOVEMENT_SPEED, 1.1F)
                .add(Attributes.ATTACK_DAMAGE, 4)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.4);
    }

    // Orcas roam huge ranges — give them the widest radius of any BFS mob.
    @Override
    protected float wanderRadiusXZ() { return 80f; }
    @Override
    protected float wanderRadiusY() { return 32f; }
    @Override
    protected int wanderWeight() { return 9; }
    @Override
    protected int idleWeight() { return 1; }

    public static boolean canTriggerSurfaceBreach(boolean inWater, boolean onGround, int blockY, int surfaceY) {
        return EntityAnimationPredicates.canOrcaTriggerSurfaceBreach(inWater, onGround, blockY, surfaceY);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (MovementIntentOverrides.active(this)) return;
        if (!(level() instanceof ServerLevel sl)) return;
        if (!isInWaterOrBubble()) {
            if (onGround()) {
                breachTicks = 0;
                airTicks = Math.max(airTicks, 200);
            } else if (breachTicks > 0) {
                breachTicks--;
            }
            return;
        }
        if (breachTicks > 0) breachTicks--;
        if (airTicks > 0) { airTicks--; return; }
        BlockPos here = blockPosition();
        int surface = sl.getHeight(Heightmap.Types.WORLD_SURFACE_WG, here.getX(), here.getZ());
        if (here.getY() < surface - 1 && isInWater()) {
            Vec3 v = getDeltaMovement();
            // 0.18 — stronger run-up (0.14 → 0.22) so the orca reaches the surface with speed.
            setDeltaMovement(v.x, Math.max(v.y, 0.22), v.z);
        }
        if (canTriggerSurfaceBreach(isInWater(), onGround(), here.getY(), surface)) {
            // Breach: launch up out of the water and fire the one-shot breach animation
            // (OrcaEntityForge.tick() reads isBreaching() and triggers it for all clients).
            Vec3 v = getDeltaMovement();
            // 0.18 — Ben: "it barely breaches the surface." 0.7 b/t apexed ~3 blocks,
            // which an orca-sized body barely clears. 1.05 b/t apexes ~6.5 blocks
            // (height ≈ v²/(2×0.08)) — a proper full-body breach.
            setDeltaMovement(v.x, 1.05, v.z);
            breachTicks = 30;
            sl.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY() + 1.5, getZ(),
                    10, 0.3, 0.3, 0.3, 0.0);
            sl.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 1, getZ(),
                    6, 0.4, 0.1, 0.4, 0.0);
            sl.playSound(null, here, SoundEvents.DOLPHIN_SPLASH, SoundSource.NEUTRAL, 1.5f, 0.5f);
            airTicks = 600 + getRandom().nextInt(601);
        }
    }

    public boolean isBreaching() { return breachTicks > 0; }

    @Override public float bfsScaleMin() { return 0.9f; }
    @Override public float bfsScaleMax() { return 1.05f; }

    /**
     * Marine-mammal land-survival window: ~20s longer than the BfsAquaticEntity default.
     * Parent refills to 300 (≈16s before drown damage); we refill to 700 (≈36s) so a beached
     * orca has time to thrash back into water.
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
            this.setAirSupply(700);
        }
    }
}
