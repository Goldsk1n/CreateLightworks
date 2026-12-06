package com.goldskinmc.lightworks.content.pantilt;

import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.material.FluidState;
import com.simibubi.create.foundation.block.ProperWaterloggedBlock;
import com.goldskinmc.lightworks.registry.LightworksBlockEntities;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Mount for a Searchlight, Floodlight or Headlight placed on its {@link #FACING} side. The shaft comes in from the
 * opposite side, the one it was placed against.
 */
public class PanTiltHeadBlock extends DirectionalKineticBlock implements IBE<PanTiltHeadBlockEntity>, ProperWaterloggedBlock {
    public PanTiltHeadBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(WATERLOGGED);
    }

    /** Facing away from the clicked surface, like the lights it carries. */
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

    /** Pointing the light away from the player, as a light placed by itself does. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer != null) {
            withBlockEntityDo(level, pos, head -> head.placedFacing(placer.getDirection()));
        }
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
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbour, BlockPos neighbourPos,
            boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbour, neighbourPos, movedByPiston);
        if (!level.isClientSide) {
            withBlockEntityDo(level, pos, PanTiltHeadBlockEntity::updateSignal);
        }
    }

    /** Sneak + Wrench unlinks a head linked to a radar network first; otherwise it picks the head up. */
    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        if (level.getBlockEntity(context.getClickedPos()) instanceof PanTiltHeadBlockEntity head && head.radarNetwork() != null) {
            if (!level.isClientSide) {
                head.linkRadarNetwork(null);
                if (context.getPlayer() != null) {
                    context.getPlayer().displayClientMessage(Component.translatable("lightworks.radar.unlinked"), true);
                }
            }
            return InteractionResult.SUCCESS;
        }
        return super.onSneakWrenched(state, context);
    }

    @Override
    public Class<PanTiltHeadBlockEntity> getBlockEntityClass() {
        return PanTiltHeadBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends PanTiltHeadBlockEntity> getBlockEntityType() {
        return LightworksBlockEntities.PAN_TILT_HEAD.get();
    }
}
