package tfar.bensfintasticsharks.entity;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import tfar.bensfintasticsharks.init.ModItems;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight server-side registry of active underwater bait/chum scents.
 * Scents expire automatically after 20s and are bounded per level for zero TPS risk.
 */
public final class ChumScentRegistry {

    public static final int DEFAULT_DURATION_TICKS = 400; // 20 seconds
    public static final double SHARK_ATTRACT_RANGE = 24.0D;
    public static final int SHARK_CALM_DURATION_TICKS = 900; // 45 seconds
    private static final int MAX_SCENTS_PER_LEVEL = 64;
    private static final DustParticleOptions CHUM_CLOUD =
            new DustParticleOptions(new Vector3f(0.68F, 0.12F, 0.14F), 1.05F);

    private static final Map<ResourceKey<Level>, Map<UUID, ChumScent>> SCENTS = new ConcurrentHashMap<>();

    private ChumScentRegistry() {
    }

    public static boolean isChumBaitItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        return stack.is(ModItems.CHUM_BUCKET)
                || stack.is(ModItems.RAW_ATLANTIC_COD)
                || stack.is(ModItems.RAW_ATLANTIC_SALMON)
                || stack.is(ModItems.RAW_LOBSTER_CLAW)
                || stack.is(ModItems.RAW_LOBSTER_TAIL)
                || stack.is(Items.COD)
                || stack.is(Items.SALMON)
                || stack.is(Items.TROPICAL_FISH);
    }

    public static ChumScent addScent(ServerLevel level, Vec3 pos, @Nullable UUID itemEntityId, int durationTicks) {
        long now = level.getGameTime();
        Map<UUID, ChumScent> map = SCENTS.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
        prune(level, map, now);
        UUID key = itemEntityId != null ? itemEntityId : UUID.randomUUID();
        if (!map.containsKey(key) && map.size() >= MAX_SCENTS_PER_LEVEL) {
            map.values().stream()
                    .min(Comparator.comparingLong(ChumScent::expiresAtTick))
                    .ifPresent(oldest -> map.remove(oldest.id()));
        }
        ChumScent scent = new ChumScent(key, pos, now + Math.max(20, durationTicks), itemEntityId);
        map.put(key, scent);
        emitChumParticles(level, pos, 8);
        return scent;
    }

    public static void refreshItemScent(ServerLevel level, ItemEntity itemEntity) {
        if (!itemEntity.isAlive() || !itemEntity.isInWaterOrBubble() || !isChumBaitItem(itemEntity.getItem())) return;
        Map<UUID, ChumScent> map = SCENTS.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
        ChumScent existing = map.get(itemEntity.getUUID());
        long now = level.getGameTime();
        if (existing == null || existing.expiresAtTick() <= now) {
            addScent(level, itemEntity.position(), itemEntity.getUUID(), DEFAULT_DURATION_TICKS);
        } else {
            map.put(itemEntity.getUUID(), new ChumScent(existing.id(), itemEntity.position(),
                    existing.expiresAtTick(), itemEntity.getUUID()));
            if (now % 10 == 0) {
                emitChumParticles(level, itemEntity.position(), 3);
            }
        }
    }

    @Nullable
    public static ChumScent findNearestScent(ServerLevel level, Vec3 from, double maxRange) {
        Map<UUID, ChumScent> map = SCENTS.get(level.dimension());
        if (map == null || map.isEmpty()) return null;
        long now = level.getGameTime();
        prune(level, map, now);
        double maxDistSqr = maxRange * maxRange;
        ChumScent best = null;
        double bestDistSqr = maxDistSqr;
        for (ChumScent scent : new ArrayList<>(map.values())) {
            Vec3 pos = livePosition(level, scent);
            if (pos == null) {
                map.remove(scent.id());
                continue;
            }
            double distSqr = pos.distanceToSqr(from);
            if (distSqr <= bestDistSqr) {
                bestDistSqr = distSqr;
                best = pos.equals(scent.pos())
                        ? scent
                        : new ChumScent(scent.id(), pos, scent.expiresAtTick(), scent.itemEntityId());
            }
        }
        return best;
    }

    public static void consumeScent(ServerLevel level, ChumScent scent) {
        Map<UUID, ChumScent> map = SCENTS.get(level.dimension());
        if (map != null) {
            map.remove(scent.id());
        }
        if (scent.itemEntityId() != null) {
            Entity entity = level.getEntity(scent.itemEntityId());
            if (entity instanceof ItemEntity itemEntity && itemEntity.isAlive()) {
                ItemStack stack = itemEntity.getItem();
                if (stack.getCount() > 1) {
                    stack.shrink(1);
                    itemEntity.setItem(stack);
                } else {
                    itemEntity.discard();
                }
            }
        }
        emitChumParticles(level, scent.pos(), 14);
    }

    public static void tickLevel(ServerLevel level) {
        Map<UUID, ChumScent> map = SCENTS.get(level.dimension());
        if (map == null || map.isEmpty()) return;
        long now = level.getGameTime();
        prune(level, map, now);
        if (now % 10 == 0) {
            for (ChumScent scent : List.copyOf(map.values())) {
                Vec3 pos = livePosition(level, scent);
                if (pos == null) {
                    map.remove(scent.id());
                } else {
                    emitChumParticles(level, pos, 2);
                }
            }
        }
    }

    public static void clearLevel(ServerLevel level) {
        SCENTS.remove(level.dimension());
    }

    public static void clearAll() {
        SCENTS.clear();
    }

    private static void prune(ServerLevel level, Map<UUID, ChumScent> map, long now) {
        map.entrySet().removeIf(entry -> entry.getValue().expiresAtTick() <= now
                || livePosition(level, entry.getValue()) == null);
    }

    @Nullable
    private static Vec3 livePosition(ServerLevel level, ChumScent scent) {
        if (scent.itemEntityId() == null) {
            return scent.pos();
        }
        Entity entity = level.getEntity(scent.itemEntityId());
        if (!(entity instanceof ItemEntity itemEntity) || !itemEntity.isAlive() || !itemEntity.isInWaterOrBubble()) {
            return null;
        }
        return itemEntity.position();
    }

    private static void emitChumParticles(ServerLevel level, Vec3 pos, int count) {
        level.sendParticles(CHUM_CLOUD, pos.x, pos.y + 0.15D, pos.z, count, 0.35D, 0.2D, 0.35D, 0.01D);
        level.sendParticles(ParticleTypes.BUBBLE, pos.x, pos.y + 0.15D, pos.z, Math.max(1, count / 2),
                0.25D, 0.15D, 0.25D, 0.02D);
    }

    public record ChumScent(UUID id, Vec3 pos, long expiresAtTick, @Nullable UUID itemEntityId) {
    }
}
