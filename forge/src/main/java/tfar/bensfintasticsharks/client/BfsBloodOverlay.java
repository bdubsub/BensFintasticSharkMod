package tfar.bensfintasticsharks.client;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;

/**
 * Red screen tint overlays were removed for RC4; retains the water-impact check helper for callers.
 */
public final class BfsBloodOverlay {
    private BfsBloodOverlay() {
    }

    public static boolean recordImpact(Level level, int targetEntityId, double x, double y, double z) {
        if (level == null) return false;
        BlockPos impact = BlockPos.containing(x, y, z);
        return level.getFluidState(impact).is(FluidTags.WATER);
    }
}
