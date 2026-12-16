package tfar.bensfintasticsharks.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import tfar.bensfintasticsharks.BensFintasticSharks;
import tfar.bensfintasticsharks.dive.DiveOxygenManager;
import tfar.bensfintasticsharks.dive.DiveSuitEligibility;
import tfar.bensfintasticsharks.dive.DiveTravelController;

/** Draws the local player's full-suit oxygen reserve as a compact textured dive gauge. */
public final class DiveOxygenHud {

    public static final ResourceLocation BAR_TEXTURE = BensFintasticSharks.id("textures/gui/dive_oxygen_bar.png");
    public static final ResourceLocation DASH_TEXTURE = BensFintasticSharks.id("textures/gui/dive_dash_bar.png");
    public static final int BAR_WIDTH = 182;
    public static final int BAR_HEIGHT = 12;
    public static final int TEXTURE_HEIGHT = 48;
    public static final int INNER_INSET_X = 3;
    public static final int INNER_WIDTH = BAR_WIDTH - INNER_INSET_X * 2;
    public static final int DASH_WIDTH = 31;
    public static final int DASH_HEIGHT = 11;
    public static final int DASH_TEXTURE_HEIGHT = 33;
    public static final int DASH_INNER_INSET_X = 2;
    public static final int DASH_INNER_WIDTH = 26;
    public static final int DEFAULT_HUD_STACK_HEIGHT = 59;
    public static final int HUD_RESERVED_HEIGHT = 25;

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
        return screenHeight - effectiveStack - 5;
    }

    public static int fillRowV(float ratio) {
        if (ratio >= 0.30f) return BAR_HEIGHT;      // Healthy aqua-blue fill
        if (ratio >= 0.15f) return BAR_HEIGHT * 2;  // Low oxygen amber-yellow warning
        return BAR_HEIGHT * 3;                      // Critical oxygen crimson-red alert
    }

    public static int labelColor(float ratio) {
        if (ratio >= 0.30f) return 0xFFB8ECFF;
        if (ratio >= 0.15f) return 0xFFFFE07A;
        return 0xFFFF6E6E;
    }

    public static String formatRemainingTime(int remainingTicks) {
        int totalSeconds = Math.max(0, (remainingTicks + 19) / 20);
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return String.format("%d:%02d", minutes, seconds);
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
        float ratio = Mth.clamp(remaining / (float) DiveOxygenManager.MAX_RESERVE_TICKS, 0.0f, 1.0f);
        int hudStackHeight = minecraft.gui instanceof ForgeGui forgeGui
                ? Math.max(forgeGui.leftHeight, forgeGui.rightHeight)
                : DEFAULT_HUD_STACK_HEIGHT;
        int x = (event.getWindow().getGuiScaledWidth() - BAR_WIDTH) / 2;
        int y = barY(event.getWindow().getGuiScaledHeight(), hudStackHeight);
        var graphics = event.getGuiGraphics();

        Component label = Component.translatable("hud.bensfintasticsharks.oxygen_label")
                .append(" ")
                .append(formatRemainingTime(remaining));
        graphics.drawCenteredString(minecraft.font, label, x + BAR_WIDTH / 2, y - 10, labelColor(ratio));

        RenderSystem.enableBlend();
        // Empty metal gauge backdrop + chamfered frame
        graphics.blit(BAR_TEXTURE, x, y, 0, 0, BAR_WIDTH, BAR_HEIGHT, BAR_WIDTH, TEXTURE_HEIGHT);
        int fillWidth = Math.round(INNER_WIDTH * ratio);
        if (fillWidth > 0) {
            int rowV = fillRowV(ratio);
            graphics.blit(BAR_TEXTURE, x + INNER_INSET_X, y, INNER_INSET_X, rowV,
                    fillWidth, BAR_HEIGHT, BAR_WIDTH, TEXTURE_HEIGHT);
        }

        // Compact swim-dash thruster gauge beside the O2 bar while in water
        if (minecraft.player != null && minecraft.player.isInWaterOrBubble()) {
            int dashX = x + BAR_WIDTH + 5;
            int dashY = y + 1;
            float dashRatio = DiveTravelController.dashMeterRatio(minecraft.player);
            boolean dashReady = DiveTravelController.isDashReady(minecraft.player);
            boolean dashing = DiveTravelController.isSwimDashing(minecraft.player);
            graphics.blit(DASH_TEXTURE, dashX, dashY, 0, 0, DASH_WIDTH, DASH_HEIGHT, DASH_WIDTH, DASH_TEXTURE_HEIGHT);
            int dashFill = Math.round(DASH_INNER_WIDTH * dashRatio);
            if (dashFill > 0) {
                int dashRowV = (dashReady || dashing) ? DASH_HEIGHT * 2 : DASH_HEIGHT;
                graphics.blit(DASH_TEXTURE, dashX + DASH_INNER_INSET_X, dashY,
                        DASH_INNER_INSET_X, dashRowV, dashFill, DASH_HEIGHT, DASH_WIDTH, DASH_TEXTURE_HEIGHT);
            }
            int dashLabelColor = (dashReady || dashing) ? 0xFF9DF2FF : 0xFF7D95AA;
            graphics.drawCenteredString(minecraft.font,
                    Component.translatable("hud.bensfintasticsharks.dash_label"),
                    dashX + DASH_WIDTH / 2, y - 10, dashLabelColor);
        }
        RenderSystem.disableBlend();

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
