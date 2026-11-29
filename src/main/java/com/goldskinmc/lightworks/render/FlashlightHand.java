package com.goldskinmc.lightworks.render;

import com.goldskinmc.lightworks.content.carried.FlashlightItem;
import com.goldskinmc.lightworks.content.carried.FlashlightPress;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.Nullable;

/**
 * The Flashlight in first person: Minecraft's own hand pose, swing and equip (we return false, so it still applies
 * them), with the {@link FlashlightPress} put in front of them, a slight dip of the lamp about the hand when its switch
 * is pressed. Turning about the hand, where Minecraft's pose puts it at rest, keeps the fist in place and tips the lens.
 * Kept small (owner, Nov 18, over no motion, 4 degrees, a Potato Cannon-style kick and a Linked Controller-style raised
 * pose while lit): the switch sliding and the light coming on say the most. In third person a lit Flashlight's arm
 * points where the player looks ({@link FlashlightArmPose}), as Create's Potato Cannon is held, so the lamp is aimed
 * the way its beam goes; unlit, or while the arm swings, the usual pose.
 */
public final class FlashlightHand implements IClientItemExtensions {
    /** Degrees the lens tips down at the press's lowest. */
    private static final float TIP = 2;
    /** Blocks the hand sinks at the press's lowest. */
    private static final float SINK = 0.01f;

    /** Whether {@code entity}'s arm holding {@code stack} is raised to aim it: lit, and not swinging. */
    public static boolean aims(LivingEntity entity, ItemStack stack) {
        return FlashlightItem.isOn(stack) && !entity.swinging;
    }

    @Override
    @Nullable
    public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        return aims(entity, stack) ? FlashlightArmPose.AIMING.getValue() : null;
    }

    @Override
    public boolean applyForgeHandTransform(PoseStack poseStack, LocalPlayer player, HumanoidArm arm, ItemStack itemInHand,
            float partialTick, float equipProcess, float swingProcess) {
        InteractionHand hand = arm == player.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        long now = player.level().getGameTime();
        if (FlashlightPress.pressing(hand, now, partialTick)) {
            // A right-click the item consumes makes Minecraft lower the hand as if the item were just equipped
            // (Minecraft.startUseItem calls ItemInHandRenderer.itemUsed): the lamp dropped 0.6 blocks and rose again
            // over 3 ticks. Its arm pose lowers by 0.6 times the equip progress, so lift that back while the switch is
            // pressed, as Create's Potato Cannon ignores the equip progress after a shot
            poseStack.translate(0, 0.6f * equipProcess, 0);
        }
        float depth = FlashlightPress.depth(hand, now, partialTick);
        if (depth > 0) {
            // Minecraft's rest pose for a held item (ItemInHandRenderer.applyItemArmTransform)
            float side = arm == HumanoidArm.RIGHT ? 1 : -1;
            poseStack.translate(side * 0.56f, -0.52f - SINK * depth, -0.72f);
            poseStack.mulPose(Axis.XP.rotationDegrees(-TIP * depth));
            poseStack.translate(side * -0.56f, 0.52f, 0.72f);
        }
        return false;
    }
}
