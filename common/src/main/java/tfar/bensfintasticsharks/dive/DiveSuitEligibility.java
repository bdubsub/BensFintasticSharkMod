package tfar.bensfintasticsharks.dive;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import tfar.bensfintasticsharks.init.ModItems;

/** Shared equipment and fluid predicate used by server travel and client prediction. */
public final class DiveSuitEligibility {
    private DiveSuitEligibility() {
    }

    public static Result evaluate(Player player) {
        boolean fullSuit = isDivePiece(player.getItemBySlot(EquipmentSlot.HEAD), ModItems.DIVE_HELMET)
                && isDivePiece(player.getItemBySlot(EquipmentSlot.CHEST), ModItems.DIVE_CHESTPLATE)
                && isDivePiece(player.getItemBySlot(EquipmentSlot.LEGS), ModItems.DIVE_LEGGINGS)
                && isDivePiece(player.getItemBySlot(EquipmentSlot.FEET), ModItems.DIVE_BOOTS);
        boolean submergedEyes = player.isEyeInFluid(FluidTags.WATER);
        boolean waterContact = player.isInWaterOrBubble();
        boolean eligible = fullSuit && !player.isCreative() && !player.isSpectator() && waterContact;
        return new Result(fullSuit, submergedEyes, waterContact, eligible);
    }

    public static boolean isInBubbleColumn(Player player) {
        if (player == null || player.level() == null) return false;
        BlockPos feet = player.blockPosition();
        BlockPos eyes = BlockPos.containing(player.getEyePosition());
        return player.level().getBlockState(feet).is(Blocks.BUBBLE_COLUMN)
                || player.level().getBlockState(eyes).is(Blocks.BUBBLE_COLUMN);
    }

    private static boolean isDivePiece(ItemStack stack, net.minecraft.world.item.Item expected) {
        return !stack.isEmpty() && stack.is(expected);
    }

    public record Result(boolean fullSuit, boolean submergedEyes, boolean waterContact, boolean eligible) {
    }
}
