package tfar.bensfintasticsharks.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tfar.bensfintasticsharks.entity.ChumScentRegistry;

import java.util.List;

/**
 * Toss or right-click into water to spread a bait scent cloud that draws nearby sharks
 * within 24 blocks to feed and enter a calm, satiated state for 45 seconds.
 */
public class ChumBucketItem extends Item {

    /** Disabled while custom chum bucket texture and rework are pending; registry ID stays save-safe. */
    public static final boolean ENABLED = false;

    public ChumBucketItem(Properties properties) {
        super(properties);
    }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!ENABLED) {
            return InteractionResultHolder.pass(stack);
        }
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        boolean aimingWater = hit.getType() == HitResult.Type.BLOCK
                && level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER);
        if (!aimingWater && !player.isInWaterOrBubble()) {
            return InteractionResultHolder.pass(stack);
        }

        if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
            Vec3 spawnPos;
            if (aimingWater) {
                BlockPos hitPos = hit.getBlockPos();
                spawnPos = Vec3.atCenterOf(hitPos);
            } else {
                spawnPos = player.getEyePosition().add(player.getLookAngle().scale(1.6D));
            }
            ItemEntity baitDrop = new ItemEntity(serverLevel, spawnPos.x, spawnPos.y, spawnPos.z, new ItemStack(this, 1));
            baitDrop.setPickUpDelay(60);
            baitDrop.setDeltaMovement(player.getLookAngle().scale(0.18D));
            serverLevel.addFreshEntity(baitDrop);
            ChumScentRegistry.addScent(serverLevel, spawnPos, baitDrop.getUUID(), ChumScentRegistry.DEFAULT_DURATION_TICKS);
            serverLevel.playSound(null, BlockPos.containing(spawnPos), SoundEvents.BUCKET_EMPTY,
                    SoundSource.PLAYERS, 0.8F, 0.9F);
            serverLevel.playSound(null, BlockPos.containing(spawnPos), SoundEvents.SLIME_SQUISH,
                    SoundSource.PLAYERS, 0.45F, 0.75F);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @Nullable Level level,
                                @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.bensfintasticsharks.chum_bucket.desc")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.bensfintasticsharks.chum_bucket.calm")
                .withStyle(ChatFormatting.AQUA));
    }
}
