package com.goldskinmc.lightworks.content.beacon;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.material.FluidState;
import com.simibubi.create.foundation.block.ProperWaterloggedBlock;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.StateDefinition;
import com.goldskinmc.lightworks.content.Housing;
import com.goldskinmc.lightworks.registry.LightworksBlockEntities;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.createmod.catnip.math.VoxelShaper;
import com.goldskinmc.lightworks.content.Dyeing;
import com.goldskinmc.lightworks.content.directional.LensFitting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A beacon whose rotor turns with the shaft coming in from behind its mount; each turn sweeps two
 * opposite beams round it.
 */
public class RotatingBeaconBlock extends DirectionalKineticBlock implements IBE<RotatingBeaconBlockEntity>,
        ProperWaterloggedBlock {
    private static final VoxelShaper SHAPE = VoxelShaper.forDirectional(Block.box(1, 0, 1, 15, 13.5, 15), Direction.UP);

    public RotatingBeaconBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(Housing.PROPERTY, Housing.DEFAULT).setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(Housing.PROPERTY, WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return withWater(defaultBlockState().setValue(FACING, context.getClickedFace()), context);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        updateWater(level, state, pos);
        return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return fluidState(state);
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(FACING).getOpposite();
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE.get(state.getValue(FACING));
    }

    /** Beams pass through lights. */
    @Override
    protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    /**
     * A Focusing Lens is fitted to both beams ({@link LensFitting}, one lens); a casing gives it a housing
     * ({@link Housing}); dyes tint the lenses and beams.
     */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hitResult) {
        ItemInteractionResult lensed = LensFitting.apply(stack, level, pos, player);
        if (lensed != ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION) {
            return lensed;
        }
        ItemInteractionResult housed = Housing.apply(stack, state, level, pos);
        if (housed != ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION) {
            return housed;
        }
        return onBlockEntityUseItemOn(level, pos, light -> Dyeing.use(stack, level, pos, player, light, light.lightState()));
    }

    /**
     * Sneak + Wrench takes a lens off first ({@link LensFitting#remove}), then a housing ({@link Housing#remove}); on a
     * plain light it picks the light up.
     */
    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        return LensFitting.remove(context) || Housing.remove(state, context) ? InteractionResult.SUCCESS
                : super.onSneakWrenched(state, context);
    }


    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbour, BlockPos neighbourPos,
            boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbour, neighbourPos, movedByPiston);
        if (!level.isClientSide) {
            withBlockEntityDo(level, pos, RotatingBeaconBlockEntity::updateSignal);
        }
    }

    @Override
    public Class<RotatingBeaconBlockEntity> getBlockEntityClass() {
        return RotatingBeaconBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends RotatingBeaconBlockEntity> getBlockEntityType() {
        return LightworksBlockEntities.ROTATING_BEACON.get();
    }
}
