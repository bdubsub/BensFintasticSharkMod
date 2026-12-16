package tfar.bensfintasticsharks.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import tfar.bensfintasticsharks.init.ModItems;

/** Improves underwater visibility while wearing the Dive Helmet, scaling further with Respiration. */
public final class DiveHelmetClarityHandler {

    public static final float FOG_DISTANCE_MULTIPLIER = 1.85F;
    public static final float RESPIRATION_MULTIPLIER_PER_LEVEL = 0.25F;
    public static final float MIN_CLARITY_FAR_PLANE = 48.0F;
    public static final float RESPIRATION_MIN_FAR_PLANE_PER_LEVEL = 12.0F;

    public static boolean hasClarity(Player player) {
        return player != null
                && !player.isSpectator()
                && player.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.DIVE_HELMET)
                && !player.hasEffect(MobEffects.BLINDNESS)
                && !player.hasEffect(MobEffects.DARKNESS);
    }

    public static int respirationLevel(Player player) {
        if (player == null) return 0;
        return Mth.clamp(EnchantmentHelper.getItemEnchantmentLevel(Enchantments.RESPIRATION,
                player.getItemBySlot(EquipmentSlot.HEAD)), 0, 3);
    }

    public static float adjustedFarPlane(float baseFarPlane) {
        return adjustedFarPlane(baseFarPlane, 0);
    }

    public static float adjustedFarPlane(float baseFarPlane, int respirationLevel) {
        int lv = Mth.clamp(respirationLevel, 0, 3);
        float mult = FOG_DISTANCE_MULTIPLIER + RESPIRATION_MULTIPLIER_PER_LEVEL * lv;
        float minFar = MIN_CLARITY_FAR_PLANE + RESPIRATION_MIN_FAR_PLANE_PER_LEVEL * lv;
        return Math.max(baseFarPlane * mult, minFar);
    }

    @SubscribeEvent
    public void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.WATER) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (!hasClarity(minecraft.player)) return;
        int resp = respirationLevel(minecraft.player);
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), -4.0F));
        event.setFarPlaneDistance(adjustedFarPlane(event.getFarPlaneDistance(), resp));
        event.setCanceled(true);
    }
}
