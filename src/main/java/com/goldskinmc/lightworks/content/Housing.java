package com.goldskinmc.lightworks.content;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.tterrag.registrate.util.entry.BlockEntry;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jetbrains.annotations.Nullable;

/**
 * A light's housing: the finish of one of Create's metals on its base and the brass round its lens, given by
 * right-clicking the placed light with that metal's casing, as Create encases a shaft. It costs nothing, and sneak + Wrench
 * takes it off again (owner, Nov 30). The default is the light as drawn, which already is the look of Create's brass and
 * train casings, so those two are not taken. A block state property, so it rides along on contraptions, trains and Sable
 * vehicles and their copies draw it with no code of their own; items keep the default look.
 */
public enum Housing implements StringRepresentable {
    DEFAULT(null),
    INDUSTRIAL_IRON(() -> AllBlocks.INDUSTRIAL_IRON_BLOCK),
    ANDESITE(() -> AllBlocks.ANDESITE_CASING),
    COPPER(() -> AllBlocks.COPPER_CASING);

    public static final EnumProperty<Housing> PROPERTY = EnumProperty.create("housing", Housing.class);

    /** Create's block that gives it; looked up late, as our blocks are built before Create's entries need be. */
    @Nullable
    private final Supplier<BlockEntry<?>> casing;
    private final String name;

    Housing(@Nullable Supplier<BlockEntry<?>> casing) {
        this.casing = casing;
        this.name = name().toLowerCase(Locale.ROOT);
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /**
     * A part's model in this housing: {@code <block>/<part>} as drawn, else its copy in this metal,
     * {@code <block>/<part>_<housing>} (written by the art script for the parts that carry brass).
     */
    public String part(String path) {
        return this == DEFAULT ? path : path + "_" + name;
    }

    /** The housing a casing in hand gives, or null for anything else (Brass and Train Casing included). */
    @Nullable
    public static Housing of(ItemStack stack) {
        for (Housing housing : values()) {
            if (housing.casing != null && housing.casing.get().isIn(stack)) {
                return housing;
            }
        }
        return null;
    }

    /**
     * Right-clicked with {@code stack}: a casing puts its housing on the light, as Create encases a shaft, with the
     * casing's sound. Passes for anything else, or a casing whose housing the light already has, so the casing is placed
     * beside it as a block, as it is beside an encased shaft.
     */
    public static ItemInteractionResult apply(ItemStack stack, BlockState state, Level level, BlockPos pos) {
        Housing housing = of(stack);
        if (housing == null || !state.hasProperty(PROPERTY) || state.getValue(PROPERTY) == housing) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            switchTo(level, pos, state.setValue(PROPERTY, housing));
            SoundType sound = housing.casing.get().get().defaultBlockState().getSoundType();
            level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2,
                    sound.getPitch() * 0.8f);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * Sneak + Wrench: a light with a housing loses it, as Create's encased shaft loses its casing, with the casing's
     * crumbs. False on a light in its default look, which the Wrench then picks up as usual.
     */
    public static boolean remove(BlockState state, UseOnContext context) {
        if (!state.hasProperty(PROPERTY) || state.getValue(PROPERTY) == DEFAULT) {
            return false;
        }
        Level level = context.getLevel();
        if (!level.isClientSide) {
            BlockPos pos = context.getClickedPos();
            Housing housing = state.getValue(PROPERTY);
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(housing.casing.get().get().defaultBlockState()));
            switchTo(level, pos, state.setValue(PROPERTY, DEFAULT));
        }
        return true;
    }

    /** Kinetic lights (the Rotating Beacon) change state as Create's encased blocks do, keeping their network. */
    private static void switchTo(Level level, BlockPos pos, BlockState state) {
        if (level.getBlockEntity(pos) instanceof KineticBlockEntity) {
            KineticBlockEntity.switchToBlockState(level, pos, state);
        } else {
            level.setBlock(pos, state, Block.UPDATE_ALL);
        }
    }
}
