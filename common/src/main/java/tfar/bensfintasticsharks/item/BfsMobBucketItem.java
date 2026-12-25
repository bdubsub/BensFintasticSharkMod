package tfar.bensfintasticsharks.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tfar.bensfintasticsharks.entity.AtlanticCodEntity;
import tfar.bensfintasticsharks.entity.AtlanticSalmonEntity;
import tfar.bensfintasticsharks.entity.BfsAquaticEntity;
import tfar.bensfintasticsharks.entity.BfsVariantHolder;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Water bucket holding a small BFS marine creature, preserving its exact skin variant,
 * body scale, health, custom name, and persistence across scoop and release.
 */
public class BfsMobBucketItem extends BucketItem {

    /** Disabled while custom bucket textures are pending; registry IDs stay save-safe. */
    public static final boolean ENABLED = false;

    public static final String TAG_VARIANT = "BfsBucketVariant";
    public static final String TAG_SCALE = "BfsBucketScale";
    public static final String TAG_HEALTH = "BfsBucketHealth";
    public static final String TAG_CUSTOM_NAME = "BfsBucketCustomName";

    private static final Map<EntityType<?>, BfsMobBucketItem> BY_ENTITY_TYPE = new ConcurrentHashMap<>();

    private final EntityType<? extends Mob> entityType;
    private final SoundEvent emptySound;

    public BfsMobBucketItem(EntityType<? extends Mob> entityType, Properties properties) {
        this(entityType, SoundEvents.BUCKET_EMPTY_FISH, properties);
    }

    public BfsMobBucketItem(EntityType<? extends Mob> entityType, SoundEvent emptySound, Properties properties) {
        super(Fluids.WATER, properties);
        this.entityType = entityType;
        this.emptySound = emptySound;
        BY_ENTITY_TYPE.put(entityType, this);
    }

    public EntityType<? extends Mob> getEntityType() {
        return entityType;
    }

    @Nullable
    public static BfsMobBucketItem bucketFor(EntityType<?> type) {
        return BY_ENTITY_TYPE.get(type);
    }

    public static void saveEntityToBucket(Mob entity, ItemStack stack) {
        CompoundTag tag = stack.getOrCreateTag();
        if (entity instanceof BfsVariantHolder holder && holder.bfsVariantCount() > 0) {
            tag.putInt(TAG_VARIANT, holder.getBfsVariantId());
        }
        if (entity instanceof BfsAquaticEntity<?> aquatic) {
            tag.putFloat(TAG_SCALE, aquatic.getBfsScale());
        } else if (entity instanceof AtlanticCodEntity cod) {
            tag.putFloat(TAG_SCALE, cod.getBfsScale());
        } else if (entity instanceof AtlanticSalmonEntity salmon) {
            tag.putFloat(TAG_SCALE, salmon.getBfsScale());
        }
        tag.putFloat(TAG_HEALTH, entity.getHealth());
        if (entity.hasCustomName() && entity.getCustomName() != null) {
            tag.putString(TAG_CUSTOM_NAME, Component.Serializer.toJson(entity.getCustomName()));
            stack.setHoverName(entity.getCustomName());
        }
    }

    public static void loadEntityFromBucket(Mob entity, ItemStack stack) {
        entity.setPersistenceRequired();
        CompoundTag tag = stack.getTag();
        if (tag == null) return;
        if (tag.contains(TAG_VARIANT) && entity instanceof BfsVariantHolder holder && holder.bfsVariantCount() > 0) {
            holder.setBfsVariantId(tag.getInt(TAG_VARIANT));
        }
        if (tag.contains(TAG_SCALE)) {
            float scale = tag.getFloat(TAG_SCALE);
            if (entity instanceof BfsAquaticEntity<?> aquatic) {
                aquatic.setBfsScale(scale);
            } else if (entity instanceof AtlanticCodEntity cod) {
                cod.setBfsScale(scale);
            } else if (entity instanceof AtlanticSalmonEntity salmon) {
                salmon.setBfsScale(scale);
            }
        }
        if (tag.contains(TAG_HEALTH)) {
            float health = tag.getFloat(TAG_HEALTH);
            if (health > 0.0F) {
                entity.setHealth(Math.min(health, entity.getMaxHealth()));
            }
        }
        if (tag.contains(TAG_CUSTOM_NAME)) {
            Component custom = Component.Serializer.fromJson(tag.getString(TAG_CUSTOM_NAME));
            if (custom != null) {
                entity.setCustomName(custom);
            }
        }
    }

    @Override
    public @NotNull net.minecraft.world.InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player,
                                                                              @NotNull net.minecraft.world.InteractionHand hand) {
        if (!ENABLED) {
            return net.minecraft.world.InteractionResultHolder.pass(player.getItemInHand(hand));
        }
        return super.use(level, player, hand);
    }

    @Override
    public void checkExtraContent(@Nullable Player player, @NotNull Level level, @NotNull ItemStack stack, @NotNull BlockPos pos) {
        if (!ENABLED) return;
        if (level instanceof ServerLevel serverLevel) {
            Entity spawned = this.entityType.spawn(serverLevel, stack, null, pos, MobSpawnType.BUCKET, true, false);
            if (spawned instanceof Mob mob) {
                loadEntityFromBucket(mob, stack);
            }
            serverLevel.gameEvent(player, GameEvent.ENTITY_PLACE, pos);
        }
    }

    @Override
    protected void playEmptySound(@Nullable Player player, @NotNull LevelAccessor level, @NotNull BlockPos pos) {
        level.playSound(player, pos, this.emptySound, SoundSource.NEUTRAL, 1.0F, 1.0F);
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @Nullable Level level,
                                @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(this.entityType);
        if (entityId != null) {
            String sciKey = "item." + entityId.getNamespace() + "." + entityId.getPath() + "_spawn_egg.scientific";
            MutableComponent sci = Component.translatable(sciKey);
            if (!sci.getString().equals(sciKey)) {
                tooltip.add(sci.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
        }
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(TAG_VARIANT)) {
            int variantId = tag.getInt(TAG_VARIANT);
            SpawnEggItem rawEgg = SpawnEggItem.byId(this.entityType);
            if (rawEgg instanceof BfsSpawnEggItem egg && egg.hasVariants()) {
                String label = BfsSpawnEggItem.formatVariantLabel(variantId, egg.variantCount(), egg.variantName(variantId), true);
                tooltip.add(Component.literal(label).withStyle(egg.variantColor(variantId)));
            } else {
                tooltip.add(Component.literal("Variant " + (variantId + 1)).withStyle(ChatFormatting.GRAY));
            }
        }
        if (tag != null && tag.contains(TAG_SCALE)) {
            tooltip.add(Component.translatable("tooltip.bensfintasticsharks.bucket.scale",
                    String.format("%.2fx", tag.getFloat(TAG_SCALE)))
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
    }
}
