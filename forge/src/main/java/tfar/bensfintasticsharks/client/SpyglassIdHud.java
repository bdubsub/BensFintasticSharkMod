package tfar.bensfintasticsharks.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import tfar.bensfintasticsharks.BensFintasticSharks;
import tfar.bensfintasticsharks.entity.AbstractSharkEntity;
import tfar.bensfintasticsharks.entity.BfsAquaticEntity;
import tfar.bensfintasticsharks.entity.BfsVariantHolder;
import tfar.bensfintasticsharks.gore.BfsClientGoreConfig;
import tfar.bensfintasticsharks.item.BfsSpawnEggItem;

/**
 * Renders a textured brushed-metal Species Identification card at top-center while scoping
 * a Ben's Fintastic Sharks creature through a Spyglass (up to 96 blocks).
 */
public final class SpyglassIdHud {

    public static final ResourceLocation CARD_TEXTURE = BensFintasticSharks.id("textures/gui/spyglass_card.png");
    public static final int CARD_WIDTH = 182;
    public static final int CARD_HEIGHT = 56;
    public static final double MAX_RANGE = 96.0D;
    public static final int LINGER_TICKS = 35;

    private int lastTargetEntityId = -1;
    private long lastScopedTick = Long.MIN_VALUE;

    public static LivingEntity findTargetedBfsEntity(Minecraft minecraft, float partialTick) {
        Player player = minecraft.player;
        if (player == null || minecraft.level == null) return null;
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 look = player.getViewVector(partialTick);
        Vec3 end = eye.add(look.scale(MAX_RANGE));

        HitResult blockHit = player.pick(MAX_RANGE, partialTick, false);
        double maxDistSqr = MAX_RANGE * MAX_RANGE;
        if (blockHit.getType() != HitResult.Type.MISS) {
            maxDistSqr = blockHit.getLocation().distanceToSqr(eye);
            end = blockHit.getLocation();
        }

        AABB searchBox = player.getBoundingBox().expandTowards(look.scale(MAX_RANGE)).inflate(1.5D);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                minecraft.level,
                player,
                eye,
                end,
                searchBox,
                SpyglassIdHud::isBfsCreature,
                0.45F
        );
        if (entityHit != null && entityHit.getLocation().distanceToSqr(eye) <= maxDistSqr
                && entityHit.getEntity() instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    public static boolean isBfsCreature(Entity entity) {
        if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(living.getType());
        return id != null && BensFintasticSharks.MOD_ID.equals(id.getNamespace());
    }

    public static Component buildVariantComponent(LivingEntity target) {
        if (target instanceof BfsVariantHolder holder && holder.bfsVariantCount() > 0) {
            int variantId = holder.getBfsVariantId();
            int count = holder.bfsVariantCount();
            SpawnEggItem rawEgg = SpawnEggItem.byId(target.getType());
            if (rawEgg instanceof BfsSpawnEggItem egg && egg.hasVariants()) {
                String label = BfsSpawnEggItem.formatVariantLabel(variantId, count, egg.variantName(variantId), false);
                return Component.literal(label).withStyle(egg.variantColor(variantId));
            }
            return Component.literal("Variant " + (variantId + 1) + "/" + count).withStyle(ChatFormatting.GRAY);
        }
        return Component.translatable("hud.bensfintasticsharks.spyglass.wild_specimen").withStyle(ChatFormatting.GRAY);
    }

    public static Component buildScientificComponent(LivingEntity target) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(target.getType());
        if (id != null) {
            String key = "item." + id.getNamespace() + "." + id.getPath() + "_spawn_egg.scientific";
            MutableComponent translated = Component.translatable(key);
            if (!translated.getString().equals(key)) {
                return translated.withStyle(ChatFormatting.ITALIC);
            }
        }
        return Component.empty();
    }

    public static Component buildStatusComponent(LivingEntity target) {
        if (target instanceof AbstractSharkEntity<?> shark) {
            if (shark.isChumSatiated()) {
                return Component.translatable("hud.bensfintasticsharks.spyglass.status.satiated")
                        .withStyle(ChatFormatting.GREEN);
            }
            return switch (shark.getSharkState()) {
                case HOSTILE -> Component.translatable("hud.bensfintasticsharks.spyglass.status.hunting")
                        .withStyle(ChatFormatting.RED);
                case CURIOUS -> Component.translatable("hud.bensfintasticsharks.spyglass.status.curious")
                        .withStyle(ChatFormatting.GOLD);
                case BEACHED -> Component.translatable("hud.bensfintasticsharks.spyglass.status.beached")
                        .withStyle(ChatFormatting.YELLOW);
                default -> Component.translatable("hud.bensfintasticsharks.spyglass.status.calm")
                        .withStyle(ChatFormatting.AQUA);
            };
        }
        return Component.translatable("hud.bensfintasticsharks.spyglass.status.marine_life")
                .withStyle(ChatFormatting.AQUA);
    }

    @SubscribeEvent
    public void render(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || minecraft.options.hideGui) return;
        if (!BfsClientGoreConfig.spyglassHudEnabled()) return;

        long now = minecraft.level.getGameTime();
        LivingEntity target = null;
        float alpha = 1.0F;
        if (minecraft.player.isScoping()) {
            target = findTargetedBfsEntity(minecraft, event.getPartialTick());
            if (target != null) {
                lastTargetEntityId = target.getId();
                lastScopedTick = now;
            }
        }
        if (target == null && lastTargetEntityId >= 0) {
            long age = now - lastScopedTick;
            if (age >= 0 && age <= LINGER_TICKS) {
                Entity cached = minecraft.level.getEntity(lastTargetEntityId);
                if (cached instanceof LivingEntity living && living.isAlive()) {
                    target = living;
                    if (age > 20) {
                        alpha = Math.max(0.15F, 1.0F - (age - 20) / (float) (LINGER_TICKS - 20));
                    }
                }
            }
            if (target == null) {
                lastTargetEntityId = -1;
                return;
            }
        }
        if (target == null) return;

        int screenW = event.getWindow().getGuiScaledWidth();
        int x = (screenW - CARD_WIDTH) / 2;
        int y = 12;
        GuiGraphics graphics = event.getGuiGraphics();
        Font font = minecraft.font;

        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
        graphics.blit(CARD_TEXTURE, x, y, 0, 0, CARD_WIDTH, CARD_HEIGHT, CARD_WIDTH, CARD_HEIGHT);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();

        int aMask = (Math.max(40, Math.round(alpha * 255.0F)) << 24);
        int leftX = x + 10;
        int rightX = x + CARD_WIDTH - 10;

        // Row 1: Common Name + Distance
        int meters = Math.max(1, Math.round(minecraft.player.distanceTo(target)));
        Component distText = Component.literal(meters + "m");
        int distW = font.width(distText);
        String nameStr = font.plainSubstrByWidth(target.getDisplayName().getString(), CARD_WIDTH - 24 - distW);
        graphics.drawString(font, Component.literal(nameStr).withStyle(ChatFormatting.BOLD), leftX, y + 9, aMask | 0xEAF7FF, true);
        graphics.drawString(font, distText, rightX - distW, y + 9, aMask | 0x8CC8E0, true);

        // Row 2: Scientific Name (italic)
        Component scientific = buildScientificComponent(target);
        if (!scientific.getString().isEmpty()) {
            String sciTrim = font.plainSubstrByWidth(scientific.getString(), CARD_WIDTH - 20);
            graphics.drawString(font, Component.literal(sciTrim).withStyle(ChatFormatting.ITALIC), leftX, y + 19, aMask | 0x9EB5C7, true);
        }

        // Row 3: Variant / Skin Rarity
        Component variant = buildVariantComponent(target);
        graphics.drawString(font, variant, leftX, y + 33, aMask | 0xFFFFFF, true);

        // Row 4: Scale + Behavior State
        float scale = target instanceof BfsAquaticEntity<?> aquatic ? aquatic.getBfsScale()
                : target instanceof tfar.bensfintasticsharks.entity.AtlanticCodEntity cod ? cod.getBfsScale()
                : target instanceof tfar.bensfintasticsharks.entity.AtlanticSalmonEntity salmon ? salmon.getBfsScale()
                : 1.0F;
        Component scaleText = Component.translatable("hud.bensfintasticsharks.spyglass.scale",
                String.format("%.2fx", scale));
        graphics.drawString(font, scaleText, leftX, y + 43, aMask | 0xB8CAD8, true);

        Component status = buildStatusComponent(target);
        int statusW = font.width(status);
        graphics.drawString(font, status, rightX - statusW, y + 43, aMask | 0xFFFFFF, true);
    }
}
