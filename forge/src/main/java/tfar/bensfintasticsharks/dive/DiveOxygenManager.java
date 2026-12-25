package tfar.bensfintasticsharks.dive;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import tfar.bensfintasticsharks.network.DiveNetworking;
import tfar.bensfintasticsharks.debug.BfsDebugManager;

/** Owns the full suit's persistent oxygen reserve on the logical server. */
public final class DiveOxygenManager {

    public static final int MAX_RESERVE_TICKS = 6000;
    public static final int REAL_AIR_REFILL_TICKS = 20;
    public static final int BUBBLE_COLUMN_REFILL_TICKS = 10;
    public static final int DEFAULT_DRAIN_TICKS_PER_SECOND = 20;
    public static final int MAX_DRAIN_TICKS_PER_SECOND = 1200;
    public static final int SCHEMA = 1;
    private static final String SCHEMA_KEY = "bfs_dive_oxygen_schema";
    private static final String INITIALIZED_KEY = "bfs_dive_oxygen_initialized";
    private static final String RESERVE_KEY = "bfs_dive_oxygen_ticks";
    private static final String DRAIN_REMAINDER_KEY = "bfs_dive_oxygen_drain_remainder";
    private static final String REVISION_KEY = "bfs_dive_oxygen_revision";
    private static final String SYNC_INITIALIZED_KEY = "bfs_dive_oxygen_sync_initialized";
    private static final String SYNC_FULL_KEY = "bfs_dive_oxygen_sync_full";
    private static final String SYNC_ELIGIBLE_KEY = "bfs_dive_oxygen_sync_eligible";
    private static final String SYNC_MOVEMENT_KEY = "bfs_dive_oxygen_sync_movement";
    private static final String SYNC_OXYGEN_KEY = "bfs_dive_oxygen_sync_oxygen";
    private static final String SYNC_DRAIN_KEY = "bfs_dive_oxygen_sync_drain";
    private static volatile int drainTicksPerSecond = DEFAULT_DRAIN_TICKS_PER_SECOND;

    private DiveOxygenManager() {
    }

    public static void tick(Player player) {
        DiveSuitEligibility.Result eligibility = DiveSuitEligibility.evaluate(player);
        CompoundTag data = player.getPersistentData();
        Initialization initialization = eligibility.fullSuit() ? ensureInitialized(data) : inspect(data);
        int before = data.contains(RESERVE_KEY) ? readReserve(data) : 0;
        int reserve = initialization.supported() ? before : 0;
        boolean modeAllowed = !player.isCreative() && !player.isSpectator();
        if (eligibility.fullSuit() && modeAllowed && initialization.supported() && !initialization.corrupt()) {
            boolean submerged = eligibility.submergedEyes();
            boolean externalBreathing = player.hasEffect(MobEffects.WATER_BREATHING);
            boolean inBubbleColumn = submerged && DiveSuitEligibility.isInBubbleColumn(player);
            String transition = "steady";
            boolean consumed = false;
            boolean refilled = false;
            if (inBubbleColumn && !externalBreathing) {
                int bubbleRefill = effectiveBubbleRefillTicks(player);
                if (reserve < MAX_RESERVE_TICKS) {
                    reserve = Math.min(MAX_RESERVE_TICKS, reserve + bubbleRefill);
                    writeReserve(data, reserve);
                    refilled = true;
                    transition = reserve == MAX_RESERVE_TICKS ? "bubble_refill_complete" : "bubble_refilled";
                } else {
                    transition = "bubble_full";
                }
                if (DiveSuitEligibility.soulSpeedLevel(player) > 0) {
                    DiveTravelController.refillAllDashCharges(player);
                    DiveTravelController.grantVentSurge(player, DiveTravelController.VENT_SURGE_DURATION_TICKS);
                    if (player instanceof ServerPlayer sp && sp.tickCount % 20 == 0 && sp.getRandom().nextFloat() < 0.04F) {
                        var boots = sp.getItemBySlot(EquipmentSlot.FEET);
                        if (!boots.isEmpty()) {
                            boots.hurtAndBreak(1, sp, p -> p.broadcastBreakEvent(EquipmentSlot.FEET));
                        }
                    }
                }
                player.setAirSupply(player.getMaxAirSupply());
            } else if (submerged && !externalBreathing) {
                int effectiveDrain = effectiveDrainTicksPerSecond(player);
                int accumulatedDrain = data.getInt(DRAIN_REMAINDER_KEY) + effectiveDrain;
                int drain = accumulatedDrain / 20;
                data.putInt(DRAIN_REMAINDER_KEY, accumulatedDrain % 20);
                if (reserve > 0 && drain > 0) {
                    reserve = Math.max(0, reserve - drain);
                    writeReserve(data, reserve);
                    consumed = true;
                    transition = reserve == 0 ? "reserve_empty" : "consumed";
                    if (reserve > 0) {
                        player.setAirSupply(player.getMaxAirSupply());
                    } else if (player.getAirSupply() > 0) {
                        player.setAirSupply(0);
                    }
                } else if (reserve == 0) {
                    if (player.getAirSupply() > 0) {
                        player.setAirSupply(0);
                    }
                    transition = "empty";
                } else {
                    player.setAirSupply(player.getMaxAirSupply());
                    transition = "drain_paused";
                }
            } else if (!submerged && reserve < MAX_RESERVE_TICKS) {
                int airRefill = effectiveAirRefillTicks(player);
                reserve = Math.min(MAX_RESERVE_TICKS, reserve + airRefill);
                writeReserve(data, reserve);
                refilled = true;
                transition = reserve == MAX_RESERVE_TICKS ? "refill_complete" : "refilled";
                player.setAirSupply(player.getMaxAirSupply());
            } else if (!submerged) {
                player.setAirSupply(player.getMaxAirSupply());
                transition = "air_full";
            } else if (externalBreathing) {
                transition = "external_breathing";
            }

            if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
                BfsDebugManager.recordDiveOxygen(serverPlayer, eligibility, before, reserve,
                        transition, consumed, refilled, externalBreathing ? "water_breathing" : "none");
            }
        } else if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                && ((eligibility.fullSuit() && modeAllowed)
                || initialization.unsupported() || initialization.corrupt())) {
            BfsDebugManager.recordDiveOxygen(serverPlayer, eligibility, before, reserve,
                    initialization.reason(), false, false, initialization.reason());
        }
        sync(player, eligibility, reserve, initialization);
    }

    public static void syncNow(ServerPlayer player) {
        player.getPersistentData().remove(SYNC_INITIALIZED_KEY);
        tick(player);
    }

    public static void setReserve(ServerPlayer player, int ticks) {
        CompoundTag data = player.getPersistentData();
        Initialization initialization = ensureInitialized(data);
        if (!initialization.supported()) return;
        writeReserve(data, Math.max(0, Math.min(MAX_RESERVE_TICKS, ticks)));
        data.putInt(DRAIN_REMAINDER_KEY, 0);
        refreshSync(player);
    }

    /** Deducts oxygen reserve ticks (e.g. Swim-Dash O2 burst or Thorns shock discharge) and syncs immediately. */
    public static int consumeReserve(Player player, int amountTicks) {
        if (player == null || amountTicks <= 0 || player.isCreative() || player.isSpectator()) {
            return player == null ? 0 : storedReserve(player);
        }
        CompoundTag data = player.getPersistentData();
        Initialization initialization = ensureInitialized(data);
        if (!initialization.supported()) return 0;
        int next = Math.max(0, readReserve(data) - amountTicks);
        writeReserve(data, next);
        if (player instanceof ServerPlayer serverPlayer) {
            refreshSync(serverPlayer);
        }
        return next;
    }

    public static int effectiveAirRefillTicks(Player player) {
        // Respiration closed-circuit scrubber refills 30% slower at the surface.
        return respirationLevel(player) > 0 ? Math.max(1, (REAL_AIR_REFILL_TICKS * 7) / 10) : REAL_AIR_REFILL_TICKS;
    }

    public static int effectiveBubbleRefillTicks(Player player) {
        int base = respirationLevel(player) > 0
                ? Math.max(1, (BUBBLE_COLUMN_REFILL_TICKS * 7) / 10)
                : BUBBLE_COLUMN_REFILL_TICKS;
        // Soul Speed doubles bubble-column refill rate.
        return DiveSuitEligibility.soulSpeedLevel(player) > 0 ? base * 2 : base;
    }

    public static int storedReserve(Player player) {
        CompoundTag data = player.getPersistentData();
        return data.contains(RESERVE_KEY) ? readReserve(data) : 0;
    }

    public static int drainTicksPerSecond() {
        return drainTicksPerSecond;
    }

    public static int respirationLevel(Player player) {
        if (player == null) return 0;
        return Mth.clamp(EnchantmentHelper.getItemEnchantmentLevel(Enchantments.RESPIRATION,
                player.getItemBySlot(EquipmentSlot.HEAD)), 0, 3);
    }

    /**
     * Effective oxygen drain ticks per second accounting for Respiration on the Dive Helmet:
     * Level 0: 100% (5:00), Level I: 75% (6:40), Level II: 60% (8:20), Level III: 50% (10:00).
     */
    public static int effectiveDrainTicksPerSecond(Player player) {
        int base = drainTicksPerSecond;
        if (base <= 0) return 0;
        return switch (respirationLevel(player)) {
            case 1 -> Math.max(1, (base * 3 + 2) / 4);
            case 2 -> Math.max(1, (base * 3 + 2) / 5);
            case 3 -> Math.max(1, (base + 1) / 2);
            default -> base;
        };
    }

    public static int setDrainTicksPerSecond(int ticksPerSecond) {
        drainTicksPerSecond = Math.max(0, Math.min(MAX_DRAIN_TICKS_PER_SECOND, ticksPerSecond));
        return drainTicksPerSecond;
    }

    public static void resetDebugSettings() {
        drainTicksPerSecond = DEFAULT_DRAIN_TICKS_PER_SECOND;
    }

    public static void refreshSync(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        data.remove(SYNC_INITIALIZED_KEY);
        DiveSuitEligibility.Result eligibility = DiveSuitEligibility.evaluate(player);
        Initialization initialization = eligibility.fullSuit() ? ensureInitialized(data) : inspect(data);
        int reserve = initialization.supported() ? storedReserve(player) : 0;
        sync(player, eligibility, reserve, initialization);
    }

    public static void copy(Player original, Player replacement) {
        CompoundTag source = original.getPersistentData();
        if (!source.contains(SCHEMA_KEY) && !source.contains(INITIALIZED_KEY) && !source.contains(RESERVE_KEY)) return;
        CompoundTag target = replacement.getPersistentData();
        target.putInt(SCHEMA_KEY, source.getInt(SCHEMA_KEY));
        target.putBoolean(INITIALIZED_KEY, source.getBoolean(INITIALIZED_KEY));
        target.putInt(RESERVE_KEY, source.getInt(RESERVE_KEY));
        if (source.contains(REVISION_KEY)) {
            target.putLong(REVISION_KEY, source.getLong(REVISION_KEY));
        }
        target.remove(SYNC_INITIALIZED_KEY);
    }

    public static int readReserve(Player player) {
        Initialization initialization = ensureInitialized(player.getPersistentData());
        return initialization.supported() ? readReserve(player.getPersistentData()) : 0;
    }

    public static int schema(Player player) {
        return player.getPersistentData().getInt(SCHEMA_KEY);
    }

    public static long revision(Player player) {
        return player.getPersistentData().getLong(REVISION_KEY);
    }

    public static boolean supportsSchema(Player player) {
        return ensureInitialized(player.getPersistentData()).supported();
    }

    private static Initialization inspect(CompoundTag data) {
        if (data.contains(SCHEMA_KEY) && data.getInt(SCHEMA_KEY) > SCHEMA) {
            return new Initialization(false, false, true, "schema_unsupported");
        }
        if (data.getInt(SCHEMA_KEY) == SCHEMA && data.getBoolean(INITIALIZED_KEY)
                && data.contains(RESERVE_KEY) && data.getInt(RESERVE_KEY) >= 0
                && data.getInt(RESERVE_KEY) <= MAX_RESERVE_TICKS) {
            return new Initialization(true, false, false, "supported");
        }
        return new Initialization(true, false, false, "uninitialized");
    }

    private static Initialization ensureInitialized(CompoundTag data) {
        boolean hasSchema = data.contains(SCHEMA_KEY);
        boolean hasInitialized = data.contains(INITIALIZED_KEY);
        boolean hasReserve = data.contains(RESERVE_KEY);
        int schema = data.getInt(SCHEMA_KEY);
        if (hasSchema && schema > SCHEMA) {
            return new Initialization(false, false, true, "schema_unsupported");
        }
        if (!hasSchema && !hasInitialized && !hasReserve) {
            data.putInt(SCHEMA_KEY, SCHEMA);
            data.putBoolean(INITIALIZED_KEY, true);
            data.putInt(RESERVE_KEY, MAX_RESERVE_TICKS);
            return new Initialization(true, false, false, "initialized");
        }
        if (schema == SCHEMA && data.getBoolean(INITIALIZED_KEY)) {
            int reserve = data.getInt(RESERVE_KEY);
            if (!hasReserve || reserve < 0 || reserve > MAX_RESERVE_TICKS) {
                writeReserve(data, 0);
                return new Initialization(true, true, false, "state_corrupt");
            }
            return new Initialization(true, false, false, "supported");
        }
        if (schema == SCHEMA && !hasInitialized && !hasReserve) {
            data.putBoolean(INITIALIZED_KEY, true);
            data.putInt(RESERVE_KEY, MAX_RESERVE_TICKS);
            return new Initialization(true, false, false, "initialized");
        }
        if (schema == SCHEMA) {
            writeReserve(data, 0);
            return new Initialization(true, true, false, "state_corrupt");
        }
        return new Initialization(false, true, false, "state_corrupt");
    }

    private static int readReserve(CompoundTag data) {
        return Math.max(0, Math.min(MAX_RESERVE_TICKS, data.getInt(RESERVE_KEY)));
    }

    private static void writeReserve(CompoundTag data, int reserve) {
        data.putInt(SCHEMA_KEY, SCHEMA);
        data.putBoolean(INITIALIZED_KEY, true);
        data.putInt(RESERVE_KEY, Math.max(0, Math.min(MAX_RESERVE_TICKS, reserve)));
    }

    private static void sync(Player player, DiveSuitEligibility.Result eligibility, int reserve,
                             Initialization initialization) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        CompoundTag data = player.getPersistentData();
        boolean modeAllowed = !player.isCreative() && !player.isSpectator();
        String movementMode = eligibility.eligible() && initialization.supported() ? "seabed" : "vanilla";
        boolean externalBreathing = player.hasEffect(MobEffects.WATER_BREATHING);
        boolean inBubbleColumn = eligibility.submergedEyes() && DiveSuitEligibility.isInBubbleColumn(player);
        String oxygenMode = !eligibility.fullSuit() || !modeAllowed || !initialization.supported() ? "vanilla"
                : externalBreathing ? "external_breathing"
                : inBubbleColumn ? "bubble_column"
                : eligibility.submergedEyes() ? reserve > 0 ? "protected" : "empty" : "air";
        int effectiveDrain = effectiveDrainTicksPerSecond(player);
        boolean initialized = data.getBoolean(SYNC_INITIALIZED_KEY);
        boolean modeChanged = !initialized
                || data.getBoolean(SYNC_FULL_KEY) != eligibility.fullSuit()
                || data.getBoolean(SYNC_ELIGIBLE_KEY) != eligibility.eligible()
                || !movementMode.equals(data.getString(SYNC_MOVEMENT_KEY))
                || !oxygenMode.equals(data.getString(SYNC_OXYGEN_KEY))
                || data.getInt(SYNC_DRAIN_KEY) != effectiveDrain;
        if (!modeChanged && serverPlayer.tickCount % 20 != 0) return;
        long revision = data.getLong(REVISION_KEY) + 1L;
        data.putLong(REVISION_KEY, revision);
        data.putBoolean(SYNC_INITIALIZED_KEY, true);
        data.putBoolean(SYNC_FULL_KEY, eligibility.fullSuit());
        data.putBoolean(SYNC_ELIGIBLE_KEY, eligibility.eligible());
        data.putString(SYNC_MOVEMENT_KEY, movementMode);
        data.putString(SYNC_OXYGEN_KEY, oxygenMode);
        data.putInt(SYNC_DRAIN_KEY, effectiveDrain);
        DiveNetworking.send(serverPlayer, reserve, revision,
                eligibility.eligible() && initialization.supported(), movementMode, oxygenMode,
                effectiveDrain);
    }

    private record Initialization(boolean supported, boolean corrupt, boolean unsupported, String reason) {
    }
}
