package tfar.bensfintasticsharks.entity;

/**
 * Marks BFS entities that ship with selectable variants. Used by the spawn-egg cycling
 * feature so the player can pre-pick which variant the next-spawned mob will use.
 * Variants are addressed by zero-based index; out-of-range values wrap.
 */
public interface BfsVariantHolder {
    java.util.concurrent.ConcurrentMap<Class<?>, java.lang.reflect.Method> VARIANT_GETTERS =
            new java.util.concurrent.ConcurrentHashMap<>();

    int bfsVariantCount();
    void setBfsVariantId(int id);

    /** Returns the entity's current 0-based variant index. */
    default int getBfsVariantId() {
        try {
            java.lang.reflect.Method m = VARIANT_GETTERS.computeIfAbsent(this.getClass(), cls -> {
                try {
                    return cls.getMethod("getVariant");
                } catch (NoSuchMethodException ignored) {
                    return null;
                }
            });
            if (m != null && m.invoke(this) instanceof Enum<?> e) {
                return e.ordinal();
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return 0;
    }

    /** Picks uniformly from every selectable variant for the spawn egg's Random option. */
    default int randomBfsVariantId(net.minecraft.util.RandomSource random) {
        int count = bfsVariantCount();
        return count <= 0 ? 0 : random.nextInt(count);
    }

    /** Whether a variant belongs in the spawn egg's common-only Random choice. */
    default boolean isCommonBfsVariant(int id) {
        return id >= 0 && id < bfsVariantCount();
    }

    default int randomCommonBfsVariantId(net.minecraft.util.RandomSource random) {
        int eligibleCount = 0;
        for (int id = 0; id < bfsVariantCount(); id++) {
            if (isCommonBfsVariant(id)) eligibleCount++;
        }
        if (eligibleCount == 0) return 0;
        int selected = random.nextInt(eligibleCount);
        for (int id = 0; id < bfsVariantCount(); id++) {
            if (isCommonBfsVariant(id) && selected-- == 0) return id;
        }
        return 0;
    }
}
