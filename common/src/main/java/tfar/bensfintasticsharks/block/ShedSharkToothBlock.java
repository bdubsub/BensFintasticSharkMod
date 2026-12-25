package tfar.bensfintasticsharks.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tfar.bensfintasticsharks.init.ModBlocks;
import tfar.bensfintasticsharks.init.ModEntityTypes;
import tfar.bensfintasticsharks.init.ModItems;

import java.util.List;
import java.util.function.Supplier;

/**
 * Zero-TPS waterloggable block representing a naturally shed shark tooth stuck at an angle
 * in the ocean floor (no BlockEntity, no ticking, no entity overhead). Right-click or break
 * to collect the matching species tooth with zero conservation penalty.
 */
public class ShedSharkToothBlock extends Block implements SimpleWaterloggedBlock {

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final EnumProperty<ToothSpecies> SPECIES = EnumProperty.create("species", ToothSpecies.class);
    public static final EnumProperty<ToothPose> POSE = EnumProperty.create("pose", ToothPose.class);

    private static final VoxelShape SHAPE = Block.box(4.0D, 0.0D, 4.0D, 12.0D, 9.0D, 12.0D);

    public ShedSharkToothBlock() {
        super(BlockBehaviour.Properties.of()
                .sound(SoundType.BONE_BLOCK)
                .strength(0.15F)
                .noCollission()
                .noOcclusion());
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(WATERLOGGED, true)
                .setValue(SPECIES, ToothSpecies.GREAT_WHITE)
                .setValue(POSE, ToothPose.ANGLED_LEFT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WATERLOGGED, SPECIES, POSE);
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level,
                                        @NotNull BlockPos pos, @NotNull CollisionContext context) {
        return SHAPE;
    }

    @Override
    public boolean canSurvive(@NotNull BlockState state, @NotNull LevelReader level, @NotNull BlockPos pos) {
        return Block.canSupportCenter(level, pos.below(), Direction.UP);
    }

    @Override
    public @NotNull BlockState updateShape(@NotNull BlockState state, @NotNull Direction direction,
                                           @NotNull BlockState neighborState, @NotNull LevelAccessor level,
                                           @NotNull BlockPos pos, @NotNull BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        if (direction == Direction.DOWN && !this.canSurvive(state, level, pos)) {
            return state.getValue(WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    public @NotNull FluidState getFluidState(@NotNull BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (!level.isClientSide) {
            ItemStack tooth = new ItemStack(state.getValue(SPECIES).toothItem());
            BlockState replacement = state.getValue(WATERLOGGED)
                    ? Blocks.WATER.defaultBlockState()
                    : Blocks.AIR.defaultBlockState();
            level.setBlock(pos, replacement, UPDATE_ALL);
            if (!player.addItem(tooth)) {
                popResource(level, pos, tooth);
            }
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.7F, 1.25F);
            level.playSound(null, pos, SoundEvents.BONE_BLOCK_BREAK, SoundSource.BLOCKS, 0.45F, 1.35F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public @NotNull List<ItemStack> getDrops(@NotNull BlockState state, @NotNull LootParams.Builder builder) {
        return List.of(new ItemStack(state.getValue(SPECIES).toothItem()));
    }

    /**
     * Raycasts downward up to 16 blocks from {@code origin} to find a waterlogged/open seabed spot
     * above a sturdy floor block and embeds a shed tooth block at a random horizontal facing.
     */
    @Nullable
    public static BlockPos tryPlaceOnSeabed(ServerLevel level, BlockPos origin, ToothSpecies species, RandomSource random) {
        if (species == null) return null;
        int maxDepth = tfar.bensfintasticsharks.config.BfsRuntimeConfig.toothSheddingMaxDepth();
        for (int dy = 0; dy <= maxDepth; dy++) {
            BlockPos candidate = origin.below(dy);
            if (candidate.getY() <= level.getMinBuildHeight() + 1) break;
            BlockState at = level.getBlockState(candidate);
            boolean replaceableWater = at.is(Blocks.WATER) && at.getFluidState().isSource();
            boolean replaceableAir = at.isAir();
            if (!replaceableWater && !replaceableAir) {
                continue;
            }
            BlockPos floorPos = candidate.below();
            BlockState floor = level.getBlockState(floorPos);
            if (!Block.canSupportCenter(level, floorPos, Direction.UP)) {
                continue;
            }
            // Don't embed into water or other shed teeth
            if (floor.is(ModBlocks.SHED_SHARK_TOOTH) || floor.getFluidState().is(FluidTags.WATER)) {
                continue;
            }
            Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(random);
            ToothPose[] poses = ToothPose.values();
            ToothPose pose = poses[random.nextInt(poses.length)];
            BlockState placed = ModBlocks.SHED_SHARK_TOOTH.defaultBlockState()
                    .setValue(SPECIES, species)
                    .setValue(FACING, facing)
                    .setValue(POSE, pose)
                    .setValue(WATERLOGGED, replaceableWater);
            if (level.setBlock(candidate, placed, UPDATE_ALL)) {
                return candidate;
            }
            return null;
        }
        return null;
    }

    public enum ToothPose implements StringRepresentable {
        ANGLED_LEFT("angled_left"),
        ANGLED_RIGHT("angled_right"),
        STEEP("steep"),
        FLAT("flat");

        private final String serializedName;

        ToothPose(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public @NotNull String getSerializedName() {
            return serializedName;
        }
    }

    public enum ToothSpecies implements StringRepresentable {
        GREAT_WHITE("great_white", () -> ModItems.GREAT_WHITE_SHARK_TOOTH),
        GREAT_HAMMERHEAD("great_hammerhead", () -> ModItems.GREAT_HAMMERHEAD_SHARK_TOOTH),
        COMMON_THRESHER("common_thresher", () -> ModItems.COMMON_THRESHER_SHARK_TOOTH),
        TIGER("tiger", () -> ModItems.TIGER_SHARK_TOOTH),
        SHORTFIN_MAKO("shortfin_mako", () -> ModItems.SHORTFIN_MAKO_SHARK_TOOTH),
        OCEANIC_WHITETIP("oceanic_whitetip", () -> ModItems.OCEANIC_WHITETIP_SHARK_TOOTH);

        private final String serializedName;
        private final Supplier<Item> toothSupplier;

        ToothSpecies(String serializedName, Supplier<Item> toothSupplier) {
            this.serializedName = serializedName;
            this.toothSupplier = toothSupplier;
        }

        public Item toothItem() {
            return toothSupplier.get();
        }

        @Override
        public @NotNull String getSerializedName() {
            return serializedName;
        }

        @Nullable
        public static ToothSpecies forEntityType(EntityType<?> type) {
            if (type == ModEntityTypes.GREAT_WHITE_SHARK) return GREAT_WHITE;
            if (type == ModEntityTypes.GREAT_HAMMERHEAD_SHARK) return GREAT_HAMMERHEAD;
            if (type == ModEntityTypes.COMMON_THRESHER_SHARK) return COMMON_THRESHER;
            if (type == ModEntityTypes.TIGER_SHARK) return TIGER;
            if (type == ModEntityTypes.SHORTFIN_MAKO_SHARK) return SHORTFIN_MAKO;
            if (type == ModEntityTypes.OCEANIC_WHITETIP_SHARK) return OCEANIC_WHITETIP;
            return null;
        }
    }
}
