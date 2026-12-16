package tfar.bensfintasticsharks.dive;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import tfar.bensfintasticsharks.init.ModItems;

/** Shared equipment, fluid, and Dive Suit enchantment helpers used across common and Forge modules. */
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

    public static int depthStriderLevel(Player player) {
        if (player == null) return 0;
        ItemStack boots = player.getItemBySlot(EquipmentSlot.FEET);
        if (!isDivePiece(boots, ModItems.DIVE_BOOTS)) return 0;
        return Mth.clamp(EnchantmentHelper.getItemEnchantmentLevel(Enchantments.DEPTH_STRIDER, boots), 0, 3);
    }

    public static int respirationLevel(Player player) {
        if (player == null) return 0;
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (!isDivePiece(head, ModItems.DIVE_HELMET)) return 0;
        return Mth.clamp(EnchantmentHelper.getItemEnchantmentLevel(Enchantments.RESPIRATION, head), 0, 3);
    }

    public static boolean hasDiveAquaAffinity(Player player) {
        if (player == null) return false;
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        return isDivePiece(head, ModItems.DIVE_HELMET)
                && EnchantmentHelper.getItemEnchantmentLevel(Enchantments.AQUA_AFFINITY, head) > 0;
    }

    public static int swiftSneakLevel(Player player) {
        if (player == null) return 0;
        ItemStack legs = player.getItemBySlot(EquipmentSlot.LEGS);
        if (!isDivePiece(legs, ModItems.DIVE_LEGGINGS)) return 0;
        return Mth.clamp(EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SWIFT_SNEAK, legs), 0, 3);
    }

    public static int featherFallingLevel(Player player) {
        if (player == null) return 0;
        ItemStack boots = player.getItemBySlot(EquipmentSlot.FEET);
        if (!isDivePiece(boots, ModItems.DIVE_BOOTS)) return 0;
        return Mth.clamp(EnchantmentHelper.getItemEnchantmentLevel(Enchantments.FALL_PROTECTION, boots), 0, 4);
    }

    public static int thornsLevel(Player player) {
        if (player == null) return 0;
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!isDivePiece(chest, ModItems.DIVE_CHESTPLATE)) return 0;
        return Mth.clamp(EnchantmentHelper.getItemEnchantmentLevel(Enchantments.THORNS, chest), 0, 3);
    }

    public static int soulSpeedLevel(Player player) {
        if (player == null) return 0;
        ItemStack boots = player.getItemBySlot(EquipmentSlot.FEET);
        if (!isDivePiece(boots, ModItems.DIVE_BOOTS)) return 0;
        return Mth.clamp(EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SOUL_SPEED, boots), 0, 3);
    }

    /** True when full Dive Suit + crouching underwater with Swift Sneak leggings (halves shark detection radius). */
    public static boolean isStealthStalking(Player player) {
        return player != null && player.isCrouching() && evaluate(player).fullSuit() && swiftSneakLevel(player) > 0;
    }

    /** True when full Dive Suit + Aqua Affinity helmet (silent underwater mining with +30% speed). */
    public static boolean hasSilentUnderwaterWork(Player player) {
        return player != null && evaluate(player).fullSuit() && hasDiveAquaAffinity(player);
    }

    private static boolean isDivePiece(ItemStack stack, net.minecraft.world.item.Item expected) {
        return !stack.isEmpty() && stack.is(expected);
    }

    public record Result(boolean fullSuit, boolean submergedEyes, boolean waterContact, boolean eligible) {
    }
}
