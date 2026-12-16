package tfar.bensfintasticsharks.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import tfar.bensfintasticsharks.init.ModItems;

/** Improves underwater visibility slightly while wearing the Dive Helmet. */
public final class DiveHelmetClarityHandler {

    public static final float FOG_DISTANCE_MULTIPLIER = 1.85F;
    public static final float MIN_CLARITY_FAR_PLANE = 48.0F;

    public static boolean hasClarity(Player player) {
        return player != null
                && !player.isSpectator()
                && player.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.DIVE_HELMET)
                && !player.hasEffect(MobEffects.BLINDNESS)
                && !player.hasEffect(MobEffects.DARKNESS);
    }

    public static float adjustedFarPlane(float baseFarPlane) {
        return Math.max(baseFarPlane * FOG_DISTANCE_MULTIPLIER, MIN_CLARITY_FAR_PLANE);
    }

    @SubscribeEvent
    public void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.WATER) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (!hasClarity(minecraft.player)) return;
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), -4.0F));
        event.setFarPlaneDistance(adjustedFarPlane(event.getFarPlaneDistance()));
        event.setCanceled(true);
    }
}
