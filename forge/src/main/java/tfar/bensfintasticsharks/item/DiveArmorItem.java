package tfar.bensfintasticsharks.item;

import net.minecraft.ChatFormatting;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.renderer.GeoArmorRenderer;
import software.bernie.geckolib.util.GeckoLibUtil;
import tfar.bensfintasticsharks.client.renderer.DiveArmorRenderer;

import java.util.List;
import java.util.function.Consumer;

/** Forge client bridge for the atlas backed dive armor. */
public final class DiveArmorItem extends ArmorItem implements GeoItem {
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public DiveArmorItem(ArmorMaterial material, Type type, Properties properties) {
        super(material, type, properties);
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @Nullable Level level,
                                @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        if (this.getType() == Type.HELMET) {
            tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_helmet.clarity")
                    .withStyle(ChatFormatting.AQUA));
            int resp = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.RESPIRATION, stack);
            if (resp > 0) {
                tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_helmet.respiration_bonus",
                        resp == 1 ? "25%" : resp == 2 ? "40%" : "50%")
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
            if (EnchantmentHelper.getItemEnchantmentLevel(Enchantments.AQUA_AFFINITY, stack) > 0) {
                tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_helmet.aqua_affinity_bonus")
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
        } else if (this.getType() == Type.CHESTPLATE) {
            int thorns = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.THORNS, stack);
            if (thorns > 0) {
                tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_chest.thorns_bonus")
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
        } else if (this.getType() == Type.LEGGINGS) {
            int sneak = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SWIFT_SNEAK, stack);
            if (sneak > 0) {
                tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_legs.swift_sneak_bonus")
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
        } else if (this.getType() == Type.BOOTS) {
            int depth = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.DEPTH_STRIDER, stack);
            if (depth > 0) {
                int charges = Math.min(3, 1 + depth);
                int walkPct = Math.min(3, depth) * 12;
                tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_boots.depth_strider_bonus",
                        charges, walkPct)
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
            int ff = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.FALL_PROTECTION, stack);
            if (ff > 0) {
                tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_boots.feather_falling_bonus",
                        Math.min(4, ff) * 15)
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
            int soul = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SOUL_SPEED, stack);
            if (soul > 0) {
                tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_boots.soul_speed_bonus")
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
        }
        tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_suit.set_header")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_suit.oxygen")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_suit.movement")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.bensfintasticsharks.dive_suit.mining")
                .withStyle(ChatFormatting.GRAY));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            private GeoArmorRenderer<?> renderer;

            @Override
            public @NotNull HumanoidModel<?> getHumanoidArmorModel(LivingEntity entity,
                                                                    ItemStack stack,
                                                                    EquipmentSlot slot,
                                                                    HumanoidModel<?> original) {
                if (renderer == null) {
                    renderer = new DiveArmorRenderer();
                }
                renderer.prepForRender(entity, stack, slot, original);
                return renderer;
            }
        });
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
