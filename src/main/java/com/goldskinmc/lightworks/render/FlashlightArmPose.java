package com.goldskinmc.lightworks.render;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;

/**
 * The arm holding a lit Flashlight in third person, pointed where the player looks, one-armed: as a bow's drawing arm,
 * a little in toward the body. Added to {@link HumanoidModel.ArmPose} through NeoForge's enum extension
 * ({@code META-INF/enumextensions.json}); {@link FlashlightHand#getArmPose} picks it.
 */
public final class FlashlightArmPose {
    /** Radians the arm turns in toward the body, as a bow's drawing arm. */
    public static final float INWARD = 0.1f;

    public static final EnumProxy<HumanoidModel.ArmPose> AIMING = new EnumProxy<>(HumanoidModel.ArmPose.class, false,
            (IArmPoseTransformer) FlashlightArmPose::apply);

    private FlashlightArmPose() {
    }

    private static void apply(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        ModelPart part = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        part.xRot = model.head.xRot - Mth.HALF_PI;
        part.yRot = model.head.yRot + (arm == HumanoidArm.RIGHT ? -INWARD : INWARD);
    }
}
