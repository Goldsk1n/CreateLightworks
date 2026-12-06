package com.goldskinmc.lightworks.content.directional;

import com.goldskinmc.lightworks.LightworksConfig;
import com.goldskinmc.lightworks.beam.Focus;
import com.goldskinmc.lightworks.content.BoardGate;
import com.goldskinmc.lightworks.content.Housing;
import com.goldskinmc.lightworks.content.LightState;
import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Focus box of a fitted lens, sitting on the lens and turning with it. Its first row sets the focus, 0 the widest
 * beam to 15 the narrowest; its second hands the focus to the redstone signal, which then focuses the light rather
 * than dimming it. The box shows the beam's width in degrees.
 */
public class FocusBoard extends ScrollValueBehaviour {
    public static final BehaviourType<FocusBoard> TYPE = new BehaviourType<>("lightworks_focus");
    private static final Component SET = Component.literal("◎").withStyle(ChatFormatting.BOLD);
    private static final Component REDSTONE = Component.literal("⚡").withStyle(ChatFormatting.BOLD);

    private static final Component TITLE = Component.translatable("lightworks.focus");

    private final DirectionalLightBlockEntity light;
    /** What the hover label was last made from: the focus step, whether redstone sets it, and the longest beam. */
    private int labelKey = Integer.MIN_VALUE;

    FocusBoard(DirectionalLightBlockEntity light) {
        super(TITLE, light, new OnLens(light));
        this.light = light;
        onlyActiveWhen(() -> light.lightState().lens());
    }

    /**
     * The label shown while the box is pointed at says the focus and how far it keeps full light: the Pan and Tilt boxes
     * cover the light's sides, and while one is pointed at, the goggles show nothing.
     */
    @Override
    public void tick() {
        super.tick();
        if (getWorld() == null || !getWorld().isClientSide) {
            return;
        }
        LightState state = light.lightState();
        int key = (state.focusStep() * 2 + (state.focusByRedstone() ? 1 : 0)) * 100 + LightworksConfig.maxBeamRange();
        if (key != labelKey) {
            labelKey = key;
            setLabel(Component.translatable(state.focusByRedstone() ? "lightworks.focus.hover_redstone" : "lightworks.focus.hover",
                    light.focusWidth(state.focusStep()), light.fullLightReach()));
        }
    }

    @Override
    public boolean isActive() {
        return super.isActive() && BoardGate.open(getWorld());
    }

    @Override
    public BehaviourType<?> getType() {
        return TYPE;
    }

    @Override
    public int netId() {
        return 3;
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        return false;
    }

    @Override
    public boolean readFromClipboard(HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side,
            boolean simulate) {
        return false;
    }

    @Override
    public boolean bypassesInput(ItemStack mainhandItem) {
        // Dyes, casings and lenses act on the light itself, not on its box
        return mainhandItem.getItem() instanceof DyeItem || Housing.of(mainhandItem) != null
                || LensFitting.isLens(mainhandItem);
    }

    @Override
    public void write(CompoundTag nbt, HolderLookup.Provider registries, boolean clientPacket) {
    }

    @Override
    public void read(CompoundTag nbt, HolderLookup.Provider registries, boolean clientPacket) {
    }

    @Override
    public ValueSettingsBoard createBoard(Player player, BlockHitResult hitResult) {
        return new ValueSettingsBoard(TITLE, Focus.STEPS - 1, 4, ImmutableList.of(SET, REDSTONE),
                new ValueSettingsFormatter(this::formatSettings));
    }

    @Override
    public ValueSettings getValueSettings() {
        LightState state = light.lightState();
        return new ValueSettings(state.focusByRedstone() ? 1 : 0, state.focus());
    }

    @Override
    public void setValueSettings(Player player, ValueSettings settings, boolean ctrlDown) {
        if (settings.equals(getValueSettings())) {
            return;
        }
        light.setLens(true, settings.value(), settings.row() == 1);
        playFeedbackSound(this);
    }

    /**
     * What the box itself shows: the width, or in redstone mode the sign and the signal it follows. Create fits the text
     * to the box, so "by redstone" came out too small to read.
     */
    @Override
    public String formatValue() {
        LightState state = light.lightState();
        if (state.focusByRedstone()) {
            return REDSTONE.getString() + state.focusStep();
        }
        return formatSettings(getValueSettings()).getString();
    }

    private MutableComponent formatSettings(ValueSettings settings) {
        if (settings.row() == 1) {
            return Component.empty().append(REDSTONE).append(" ")
                    .append(Component.translatable("lightworks.focus.redstone"));
        }
        return Component.empty().append(SET).append(" " + light.focusWidth(settings.value()) + "°");
    }

    /** On the lens's face, square to the beam, wherever the light points. */
    static class OnLens extends ValueBoxTransform {
        private static final float SIZE = 6f / 16;
        /** How far in front of the fitted lens's glass the box sits. */
        private static final double CLEAR = 0.6 / 16;

        private final DirectionalLightBlockEntity light;

        OnLens(DirectionalLightBlockEntity light) {
            this.light = light;
        }

        private Vec3 axis() {
            return light.beamDirection();
        }

        @Override
        public Vec3 getLocalOffset(LevelAccessor level, BlockPos pos, BlockState state) {
            return new Vec3(0.5, 0.5, 0.5).add(axis().scale(light.renderLensDistance(1) + CLEAR));
        }

        @Override
        public void rotate(LevelAccessor level, BlockPos pos, BlockState state, PoseStack ms) {
            Vec3 a = axis();
            double flat = Math.sqrt(a.x * a.x + a.z * a.z);
            float yaw = flat < 1e-6 ? 0 : (float) Math.toDegrees(Math.atan2(a.x, a.z));
            float pitch = (float) Math.toDegrees(Math.atan2(a.y, flat));
            // As Create turns a box onto a side: round the vertical, then up toward the face
            ms.mulPose(Axis.YP.rotationDegrees(yaw + 180));
            ms.mulPose(Axis.XP.rotationDegrees(pitch));
        }

        /**
         * A click anywhere on the light's outline in front of its own lens and within the rim counts: measured from the
         * glass, the narrowest focus slid it past the block's face, where the crosshair lands, and the Pan box took it.
         */
        @Override
        public boolean testHit(LevelAccessor level, BlockPos pos, BlockState state, Vec3 localHit) {
            Vec3 a = axis();
            Vec3 lens = new Vec3(0.5, 0.5, 0.5).add(a.scale(light.lightType().lensDistance()));
            Vec3 d = localHit.subtract(lens);
            double along = d.dot(a);
            double across = d.subtract(a.scale(along)).length();
            return along > -2.0 / 16 && across < light.lightType().lensHalf() + 1.5 / 16;
        }

        @Override
        public float getScale() {
            return SIZE;
        }
    }
}
