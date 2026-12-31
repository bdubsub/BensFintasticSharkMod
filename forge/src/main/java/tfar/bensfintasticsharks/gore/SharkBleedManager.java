package tfar.bensfintasticsharks.gore;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import tfar.bensfintasticsharks.config.BfsRuntimeConfig;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks lingering shark-bite wounds on the server and deals slow, knockback-free bleed
 * damage over time matching the client blood-trail duration.
 */
public final class SharkBleedManager {

    private static final Map<ResourceKey<Level>, Map<UUID, BleedEntry>> ACTIVE = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> APPLYING_BLEED = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private SharkBleedManager() {
    }

    public static boolean isApplyingBleedDamage() {
        return Boolean.TRUE.equals(APPLYING_BLEED.get());
    }

    public static void applyBleed(LivingEntity victim) {
        if (victim == null || victim.level().isClientSide || !victim.isAlive()) return;
        if (!BfsRuntimeConfig.sharkBleedEnabled()) return;
        if (victim instanceof Player player && (player.isCreative() || player.isSpectator())) return;

        int duration = BfsRuntimeConfig.sharkBleedDurationTicks();
        int interval = BfsRuntimeConfig.sharkBleedIntervalTicks();
        if (duration <= 0 || interval <= 0) return;

        Map<UUID, BleedEntry> byLevel = ACTIVE.computeIfAbsent(victim.level().dimension(),
                key -> new ConcurrentHashMap<>());
        byLevel.compute(victim.getUUID(), (id, existing) -> {
            if (existing == null) {
                return new BleedEntry(duration, interval);
            }
            existing.remainingTicks = Math.max(existing.remainingTicks, duration);
            existing.ticksUntilNextPulse = Math.max(existing.ticksUntilNextPulse, Math.min(interval, 16));
            return existing;
        });
    }

    public static boolean isBleeding(LivingEntity victim) {
        if (victim == null) return false;
        Map<UUID, BleedEntry> byLevel = ACTIVE.get(victim.level().dimension());
        return byLevel != null && byLevel.containsKey(victim.getUUID());
    }

    public static void clearEntity(Entity entity) {
        if (entity == null) return;
        Map<UUID, BleedEntry> byLevel = ACTIVE.get(entity.level().dimension());
        if (byLevel != null) {
            byLevel.remove(entity.getUUID());
        }
    }

    public static void clearAll() {
        ACTIVE.clear();
    }

    public static void tickLevel(ServerLevel level) {
        if (!BfsRuntimeConfig.sharkBleedEnabled()) {
            Map<UUID, BleedEntry> cleared = ACTIVE.remove(level.dimension());
            if (cleared != null) cleared.clear();
            return;
        }
        Map<UUID, BleedEntry> byLevel = ACTIVE.get(level.dimension());
        if (byLevel == null || byLevel.isEmpty()) return;

        int interval = BfsRuntimeConfig.sharkBleedIntervalTicks();
        float damage = BfsRuntimeConfig.sharkBleedDamage();

        var iterator = byLevel.entrySet().iterator();
        while (iterator.hasNext()) {
            var mapEntry = iterator.next();
            Entity found = level.getEntity(mapEntry.getKey());
            if (!(found instanceof LivingEntity victim) || !victim.isAlive() || victim.isRemoved()
                    || (victim instanceof Player player && (player.isCreative() || player.isSpectator()))) {
                iterator.remove();
                continue;
            }
            BleedEntry bleed = mapEntry.getValue();
            bleed.remainingTicks--;
            bleed.ticksUntilNextPulse--;
            if (bleed.ticksUntilNextPulse <= 0) {
                bleed.ticksUntilNextPulse = interval;
                APPLYING_BLEED.set(Boolean.TRUE);
                try {
                    victim.hurt(victim.damageSources().generic(), damage);
                } finally {
                    APPLYING_BLEED.set(Boolean.FALSE);
                }
                if (!victim.isAlive() || victim.isRemoved()) {
                    iterator.remove();
                    continue;
                }
            }
            if (bleed.remainingTicks <= 0) {
                iterator.remove();
            }
        }
    }

    private static final class BleedEntry {
        private int remainingTicks;
        private int ticksUntilNextPulse;

        private BleedEntry(int remainingTicks, int ticksUntilNextPulse) {
            this.remainingTicks = remainingTicks;
            this.ticksUntilNextPulse = ticksUntilNextPulse;
        }
    }
}
