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
import tfar.bensfintasticsharks.gore.BfsClientGoreConfig;

/** Draws the local player's full-suit oxygen reserve and underwater swim-dash gauge within the 182px hotbar footprint. */
public final class DiveOxygenHud {

    public static final ResourceLocation BAR_TEXTURE = BensFintasticSharks.id("textures/gui/dive_oxygen_bar.png");
    public static final ResourceLocation COMPACT_BAR_TEXTURE = BensFintasticSharks.id("textures/gui/dive_oxygen_bar_compact.png");
    public static final ResourceLocation COMPACT_BAR_2_TEXTURE = BensFintasticSharks.id("textures/gui/dive_oxygen_bar_compact_2.png");
    public static final ResourceLocation COMPACT_BAR_3_TEXTURE = BensFintasticSharks.id("textures/gui/dive_oxygen_bar_compact_3.png");
    public static final ResourceLocation DASH_TEXTURE = BensFintasticSharks.id("textures/gui/dive_dash_bar.png");
    public static final ResourceLocation DASH_CELL_2_TEXTURE = BensFintasticSharks.id("textures/gui/dive_dash_cell_2.png");
    public static final ResourceLocation DASH_CELL_3_TEXTURE = BensFintasticSharks.id("textures/gui/dive_dash_cell_3.png");
    public static final int BAR_WIDTH = 182;
    public static final int COMPACT_BAR_WIDTH = 147;
    public static final int COMPACT_BAR_2_WIDTH = 130;
    public static final int COMPACT_BAR_3_WIDTH = 120;
    public static final int BAR_HEIGHT = 12;
    public static final int TEXTURE_HEIGHT = 48;
    public static final int INNER_INSET_X = 3;
    public static final int INNER_WIDTH = BAR_WIDTH - INNER_INSET_X * 2;
    public static final int COMPACT_INNER_WIDTH = COMPACT_BAR_WIDTH - INNER_INSET_X * 2;
    public static final int DASH_GAP = 4;
    public static final int DASH_CELL_GAP = 2;
    public static final int DASH_WIDTH = 31;
    public static final int DASH_CELL_2_WIDTH = 23;
    public static final int DASH_CELL_3_WIDTH = 18;
    public static final int DASH_HEIGHT = 11;
    public static final int DASH_TEXTURE_HEIGHT = 33;
    public static final int DASH_INNER_INSET_X = 2;
    public static final int DASH_INNER_WIDTH = 26;
    public static final int DEFAULT_HUD_STACK_HEIGHT = 59;
    public static final int HUD_RESERVED_HEIGHT = 25;
    public static final float CRITICAL_OXYGEN_THRESHOLD = 0.15F;

    public static boolean shouldDisplay(Player player) {
        return player != null
                && BfsClientGoreConfig.diveHudEnabled()
                && !player.isCreative()
                && !player.isSpectator()
                && DiveSuitEligibility.evaluate(player).fullSuit();
    }

    public static boolean shouldSuppressVanillaAir(Player player, int remainingTicks) {
        return player != null
                && !player.isCreative()
                && !player.isSpectator()
                && DiveSuitEligibility.evaluate(player).fullSuit()
                && remainingTicks > 0;
    }

    public static int barY(int screenHeight, int hudStackHeight) {
        int effectiveStack = Math.max(hudStackHeight, 49);
        return screenHeight - effectiveStack - 5;
    }

    public static int hudX(int screenWidth, BfsClientGoreConfig.DiveHudPosition position) {
        return switch (position) {
            case TOP_LEFT -> 8;
            case TOP_RIGHT -> screenWidth - BAR_WIDTH - 8;
            case ABOVE_HOTBAR -> (screenWidth - BAR_WIDTH) / 2;
        };
    }

    public static int hudY(int screenHeight, int hudStackHeight, BfsClientGoreConfig.DiveHudPosition position) {
        return switch (position) {
            case TOP_LEFT, TOP_RIGHT -> 18;
            case ABOVE_HOTBAR -> barY(screenHeight, hudStackHeight);
        };
    }

    public static int fillRowV(float ratio) {
        if (ratio >= 0.30f) return BAR_HEIGHT;      // Healthy aqua-blue fill
        if (ratio >= CRITICAL_OXYGEN_THRESHOLD) return BAR_HEIGHT * 2;  // Low oxygen amber-yellow warning
        return BAR_HEIGHT * 3;                      // Critical oxygen crimson-red alert
    }

    public static int labelColor(float ratio) {
        if (ratio >= 0.30f) return 0xFFB8ECFF;
        if (ratio >= CRITICAL_OXYGEN_THRESHOLD) return 0xFFFFE07A;
        return 0xFFFF6E6E;
    }

    /** Smooth visual pulse alpha (0.55..1.0) below 15% oxygen; 1.0 otherwise. */
    public static float lowOxygenPulseAlpha(float ratio, float animTicks) {
        if (ratio >= CRITICAL_OXYGEN_THRESHOLD) return 1.0F;
        float wave = 0.5F + 0.5F * Mth.sin(animTicks * 0.35F);
        return 0.55F + 0.45F * wave;
    }

    public static String formatRemainingTime(int remainingTicks) {
        return formatRemainingTime(remainingTicks, DiveOxygenManager.DEFAULT_DRAIN_TICKS_PER_SECOND);
    }

    public static String formatRemainingTime(int remainingTicks, int drainTicksPerSecond) {
        int effectiveDrain = drainTicksPerSecond > 0 ? drainTicksPerSecond : DiveOxygenManager.DEFAULT_DRAIN_TICKS_PER_SECOND;
        int totalSeconds = Math.max(0, (remainingTicks + effectiveDrain - 1) / effectiveDrain);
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

    private static int effectiveDisplayDrain(Player player) {
        DiveClientState.Snapshot snapshot = DiveClientState.snapshot();
        if (snapshot.revision() >= 0 && snapshot.drainTicksPerSecond() > 0) {
            return snapshot.drainTicksPerSecond();
        }
        return DiveOxygenManager.effectiveDrainTicksPerSecond(player);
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

        Player player = minecraft.player;
        int remaining = estimatedRemainingTicks(minecraft);
        float ratio = Mth.clamp(remaining / (float) DiveOxygenManager.MAX_RESERVE_TICKS, 0.0f, 1.0f);
        int displayDrain = effectiveDisplayDrain(player);
        int hudStackHeight = minecraft.gui instanceof ForgeGui forgeGui
                ? Math.max(forgeGui.leftHeight, forgeGui.rightHeight)
                : DEFAULT_HUD_STACK_HEIGHT;

        BfsClientGoreConfig.DiveHudPosition position = BfsClientGoreConfig.diveHudPosition();
        int screenW = event.getWindow().getGuiScaledWidth();
        int screenH = event.getWindow().getGuiScaledHeight();
        int x = hudX(screenW, position);
        int y = hudY(screenH, hudStackHeight, position);
        var graphics = event.getGuiGraphics();

        boolean showDash = player != null && player.isInWaterOrBubble();
        int maxCharges = showDash ? DiveTravelController.maxDashCharges(player) : 0;
        int activeBarW = !showDash ? BAR_WIDTH
                : maxCharges >= 3 ? COMPACT_BAR_3_WIDTH
                : maxCharges == 2 ? COMPACT_BAR_2_WIDTH
                : COMPACT_BAR_WIDTH;
        int activeInnerW = activeBarW - INNER_INSET_X * 2;
        ResourceLocation activeBarTex = !showDash ? BAR_TEXTURE
                : maxCharges >= 3 ? COMPACT_BAR_3_TEXTURE
                : maxCharges == 2 ? COMPACT_BAR_2_TEXTURE
                : COMPACT_BAR_TEXTURE;

        float pulseAlpha = lowOxygenPulseAlpha(ratio, minecraft.level.getGameTime() + event.getPartialTick());
        int baseColor = labelColor(ratio);
        int pulsedLabelColor = (Mth.clamp(Math.round(pulseAlpha * 255.0F), 32, 255) << 24) | (baseColor & 0x00FFFFFF);

        Component label = Component.translatable("hud.bensfintasticsharks.oxygen_label")
                .append(" ")
                .append(formatRemainingTime(remaining, displayDrain));
        graphics.drawCenteredString(minecraft.font, label, x + activeBarW / 2, y - 10, pulsedLabelColor);

        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, pulseAlpha);
        // Empty metal gauge backdrop + chamfered frame
        graphics.blit(activeBarTex, x, y, 0, 0, activeBarW, BAR_HEIGHT, activeBarW, TEXTURE_HEIGHT);
        int fillWidth = Math.round(activeInnerW * ratio);
        if (fillWidth > 0) {
            int rowV = fillRowV(ratio);
            graphics.blit(activeBarTex, x + INNER_INSET_X, y, INNER_INSET_X, rowV,
                    fillWidth, BAR_HEIGHT, activeBarW, TEXTURE_HEIGHT);
        }
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        // 1..3 segmented brushed-metal swim-dash thruster cells strictly inside 182px hotbar footprint:
        //   1 cell : 147 + 4 + 31 = 182
        //   2 cells: 130 + 4 + 23 + 2 + 23 = 182
        //   3 cells: 120 + 4 + 18 + 2 + 18 + 2 + 18 = 182
        if (showDash) {
            int cellW = maxCharges >= 3 ? DASH_CELL_3_WIDTH
                    : maxCharges == 2 ? DASH_CELL_2_WIDTH
                    : DASH_WIDTH;
            ResourceLocation cellTex = maxCharges >= 3 ? DASH_CELL_3_TEXTURE
                    : maxCharges == 2 ? DASH_CELL_2_TEXTURE
                    : DASH_TEXTURE;
            int cellInnerW = cellW - 5;
            int dashGroupX = x + activeBarW + DASH_GAP;
            int dashY = y + 1;
            int totalDashW = maxCharges * cellW + (maxCharges - 1) * DASH_CELL_GAP;
            boolean anyReady = DiveTravelController.isDashReady(player);
            boolean dashing = DiveTravelController.isSwimDashing(player);
            int availCharges = DiveTravelController.availableDashCharges(player);

            for (int c = 0; c < maxCharges; c++) {
                int cx = dashGroupX + c * (cellW + DASH_CELL_GAP);
                float cellRatio = DiveTravelController.dashCellFillRatio(player, c);
                boolean cellReady = c < availCharges || (c == availCharges && dashing);
                graphics.blit(cellTex, cx, dashY, 0, 0, cellW, DASH_HEIGHT, cellW, DASH_TEXTURE_HEIGHT);
                int cFill = Math.round(cellInnerW * cellRatio);
                if (cFill > 0) {
                    int rowV = cellReady ? DASH_HEIGHT * 2 : DASH_HEIGHT;
                    graphics.blit(cellTex, cx + DASH_INNER_INSET_X, dashY,
                            DASH_INNER_INSET_X, rowV, cFill, DASH_HEIGHT, cellW, DASH_TEXTURE_HEIGHT);
                }
            }
            int dashLabelColor = (anyReady || dashing) ? 0xFF9DF2FF : 0xFF7D95AA;
            graphics.drawCenteredString(minecraft.font,
                    Component.translatable("hud.bensfintasticsharks.dash_label"),
                    dashGroupX + totalDashW / 2, y - 10, dashLabelColor);
        }
        RenderSystem.disableBlend();

        if (position == BfsClientGoreConfig.DiveHudPosition.ABOVE_HOTBAR && minecraft.gui instanceof ForgeGui forgeGui) {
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
