package tfar.bensfintasticsharks.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import tfar.bensfintasticsharks.init.ModItems;

/**
 * Hides player outer skin layers covered by equipped Dive Armor pieces during player rendering
 * so jackets, sleeves, hats, and pants overlays cannot poke through the fitted dive suit model.
 */
public final class DiveArmorSkinLayerHandler {
    private boolean saved;
    private boolean hat;
    private boolean jacket;
    private boolean leftSleeve;
    private boolean rightSleeve;
    private boolean leftPants;
    private boolean rightPants;

    public static boolean hidesHat(Player player) {
        return player.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.DIVE_HELMET);
    }

    public static boolean hidesUpperOuterLayers(Player player) {
        return player.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.DIVE_CHESTPLATE);
    }

    public static boolean hidesLowerOuterLayers(Player player) {
        return player.getItemBySlot(EquipmentSlot.LEGS).is(ModItems.DIVE_LEGGINGS)
                && player.getItemBySlot(EquipmentSlot.FEET).is(ModItems.DIVE_BOOTS);
    }

    @SubscribeEvent
    public void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        boolean hideHat = hidesHat(player);
        boolean hideUpper = hidesUpperOuterLayers(player);
        boolean hideLower = hidesLowerOuterLayers(player);
        if (!hideHat && !hideUpper && !hideLower) {
            saved = false;
            return;
        }
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        hat = model.hat.visible;
        jacket = model.jacket.visible;
        leftSleeve = model.leftSleeve.visible;
        rightSleeve = model.rightSleeve.visible;
        leftPants = model.leftPants.visible;
        rightPants = model.rightPants.visible;
        saved = true;

        if (hideHat) {
            model.hat.visible = false;
        }
        if (hideUpper) {
            model.jacket.visible = false;
            model.leftSleeve.visible = false;
            model.rightSleeve.visible = false;
        }
        if (hideLower) {
            model.leftPants.visible = false;
            model.rightPants.visible = false;
        }
    }

    @SubscribeEvent
    public void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (!saved) return;
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        model.hat.visible = hat;
        model.jacket.visible = jacket;
        model.leftSleeve.visible = leftSleeve;
        model.rightSleeve.visible = rightSleeve;
        model.leftPants.visible = leftPants;
        model.rightPants.visible = rightPants;
        saved = false;
    }
}
