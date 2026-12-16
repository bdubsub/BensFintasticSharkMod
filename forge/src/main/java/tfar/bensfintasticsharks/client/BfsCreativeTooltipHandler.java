package tfar.bensfintasticsharks.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import tfar.bensfintasticsharks.BensFintasticSharks;
import tfar.bensfintasticsharks.TextComponents;
import tfar.bensfintasticsharks.init.ModCreativeTabs;
import tfar.bensfintasticsharks.mixin.CreativeModeInventoryScreenAccessor;

import java.util.List;

/**
 * Displays the blue "Ben's Fintastic Sharks" line on BFS items while hovered inside
 * the BFS creative tab, matching the hotbar tooltip without duplicating it in the
 * search tab, hotbar, or JEI.
 */
public final class BfsCreativeTooltipHandler {

    @SubscribeEvent
    public void onItemTooltip(ItemTooltipEvent event) {
        if (!event.getFlags().isCreative()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.screen instanceof CreativeModeInventoryScreen)) return;
        if (CreativeModeInventoryScreenAccessor.bfs$getSelectedTab() != ModCreativeTabs.TAB) return;

        ResourceLocation key = ForgeRegistries.ITEMS.getKey(event.getItemStack().getItem());
        if (key == null || !BensFintasticSharks.MOD_ID.equals(key.getNamespace())) return;

        List<Component> tooltip = event.getToolTip();
        String tabName = TextComponents.TAB_TITLE.getString();
        for (Component line : tooltip) {
            if (tabName.equals(line.getString())) return;
        }
        tooltip.add(Math.min(1, tooltip.size()), TextComponents.TAB_TITLE.copy().withStyle(ChatFormatting.BLUE));
    }
}
