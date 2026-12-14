package tfar.bensfintasticsharks.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import tfar.bensfintasticsharks.dive.DiveOxygenManager;
import tfar.bensfintasticsharks.dive.DiveSuitEligibility;

/** Draws the local player's full-suit oxygen reserve as a compact, per-tick bar. */
public final class DiveOxygenHud {

    public static final int DEFAULT_HUD_STACK_HEIGHT = 59;
    public static final int HUD_RESERVED_HEIGHT = 22;

    public static boolean shouldDisplay(Player player) {
        return player != null
                && !player.isCreative()
                && !player.isSpectator()
                && DiveSuitEligibility.evaluate(player).fullSuit();
    }

    public static boolean shouldSuppressVanillaAir(Player player, int remainingTicks) {
        return shouldDisplay(player) && remainingTicks > 0;
    }

    public static int barY(int screenHeight, int hudStackHeight) {
        int effectiveStack = Math.max(hudStackHeight, 49);
        return screenHeight - effectiveStack - 2;
    }

    private static int estimatedRemainingTicks(Minecraft minecraft) {
        DiveClientState.Snapshot snapshot = DiveClientState.snapshot();
        return snapshot.revision() < 0
                ? DiveOxygenManager.MAX_RESERVE_TICKS
                : snapshot.estimatedRemainingTicks(minecraft.level.getGameTime());
    }

    @SubscribeEvent
    public void suppressVanillaAir(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() != VanillaGuiOverlay.AIR_LEVEL.type()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.options.hideGui) return;
        if (shouldSuppressVanillaAir(minecraft.player, estimatedRemainingTicks(minecraft))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void render(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.MOUNT_HEALTH.type()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.options.hideGui || !shouldDisplay(minecraft.player)) return;

        int remaining = estimatedRemainingTicks(minecraft);
        float ratio = remaining / (float) DiveOxygenManager.MAX_RESERVE_TICKS;
        int width = 180;
        int height = 7;
        int hudStackHeight = minecraft.gui instanceof ForgeGui forgeGui
                ? Math.max(forgeGui.leftHeight, forgeGui.rightHeight)
                : DEFAULT_HUD_STACK_HEIGHT;
        int x = (event.getWindow().getGuiScaledWidth() - width) / 2;
        int y = barY(event.getWindow().getGuiScaledHeight(), hudStackHeight);
        var graphics = event.getGuiGraphics();
        graphics.drawCenteredString(minecraft.font, Component.translatable("hud.bensfintasticsharks.oxygen_label"),
                x + width / 2, y - 11, 0xFFE8F5FF);
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, 0xB0000000);
        graphics.fill(x, y, x + width, y + height, 0xFF202830);
        int fillWidth = Math.round(width * ratio);
        if (fillWidth > 0) {
            int red = ratio < 0.5f ? 255 : Math.round(510.0f * (1.0f - ratio));
            int green = ratio < 0.5f ? Math.round(440.0f * ratio) : 220;
            int color = 0xFF000000 | red << 16 | green << 8 | 0x50;
            graphics.fill(x, y, x + fillWidth, y + height, color);
        }
        for (int segment = 1; segment < 20; segment++) {
            int marker = x + segment * width / 20;
            graphics.fill(marker, y, marker + 1, y + height, 0x55202028);
        }
        if (minecraft.gui instanceof ForgeGui forgeGui) {
            int reserved = Math.max(hudStackHeight, 49) + HUD_RESERVED_HEIGHT;
            forgeGui.leftHeight = Math.max(forgeGui.leftHeight, reserved);
            forgeGui.rightHeight = Math.max(forgeGui.rightHeight, reserved);
        }
    }

    @SubscribeEvent
    public void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        DiveClientState.clear();
    }
}
