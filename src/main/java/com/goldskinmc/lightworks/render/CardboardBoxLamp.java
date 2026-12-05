package com.goldskinmc.lightworks.render;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.content.LightType;
import com.goldskinmc.lightworks.content.carried.Headlamps;
import com.google.common.cache.Cache;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.equipment.armor.CardboardArmorHandler;
import com.simibubi.create.content.equipment.armor.CardboardArmorHandlerClient;
import com.simibubi.create.content.logistics.box.PackageStyles;
import java.lang.reflect.Field;
import java.util.List;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

/**
 * A headlamp on Create's cardboard box disguise. Crouching in the full cardboard set, Create draws the player as one of
 * its package boxes instead of the player model, so the head and its headlamp layer are gone; the lamp goes on the
 * box's face toward where the player looks, its lens 3 pixels below the box's top, and the beam starts there
 * ({@link #lens}). Create picks the box at random and keeps the choice to itself: its size is read from Create's cache
 * by reflection, and if that ever fails the lamp sits on a 12 by 10 box, the common size.
 */
public final class CardboardBoxLamp {
    /** The headlamp model's lens centre (model pixels) and the back of its body, which touches the box. */
    private static final float LENS_X = 8;
    private static final float LENS_Y = 7;
    private static final float BODY_BACK_Z = 3;
    /** How far the lens is ahead of the face it sits on, and below the box's top, in pixels. */
    private static final double LENS_AHEAD = BODY_BACK_Z - 0.9;
    private static final double LENS_BELOW_TOP = 3;
    private static final int FALLBACK_WIDTH = 12;
    private static final int FALLBACK_HEIGHT = 10;

    @Nullable
    private static Field boxes;
    private static boolean reflectionFailed;

    private CardboardBoxLamp() {
    }

    public static void register() {
        // After Create's own listener, which cancels the player's drawing and draws the box
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, true, RenderPlayerEvent.Pre.class, CardboardBoxLamp::render);
    }

    /** True while the player is drawn as a box: crouching, not flying, in all four cardboard pieces. */
    public static boolean hidden(Player player) {
        return CardboardArmorHandler.testForStealth(player);
    }

    /**
     * Where the lens is while {@code player} hides as a box: on the face toward their look, by the body's yaw as the box
     * turns, in the world.
     */
    public static Vec3 lens(Player player, float partialTick) {
        int[] box = box(player);
        double scale = player.getScale();
        double yaw = Math.toRadians(Mth.lerp(partialTick, player.yRotO, player.getYRot()));
        Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        double ahead = (box[0] / 2.0 + LENS_AHEAD) / 16 * scale;
        double up = (box[1] - LENS_BELOW_TOP) / 16 * scale;
        return player.getPosition(partialTick).add(forward.scale(ahead)).add(0, up, 0);
    }

    private static void render(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (!event.isCanceled() || player.isInvisible() || !hidden(player)) {
            return;
        }
        ItemStack worn = Headlamps.worn(player);
        if (!Headlamps.isFitted(worn)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player && mc.options.getCameraType() == CameraType.FIRST_PERSON) {
            return;
        }
        int[] box = box(player);
        float partialTick = event.getPartialTick();
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        // Create's own moves: back down by the crouch's offset, and a small hop on the ground while moving
        Vec3 offset = event.getRenderer().getRenderOffset((AbstractClientPlayer) player, partialTick);
        poseStack.translate(0, -offset.y, 0);
        float movement = (float) player.position().subtract(player.xo, player.yo, player.zo).length();
        if (player.onGround()) {
            poseStack.translate(0, Math.min(Math.abs(Mth.cos((AnimationTickHolder.getRenderTime() % 256) / 2.0f))
                    * -offset.y, movement * 5), 0);
        }
        float scale = player.getScale();
        poseStack.scale(scale, scale, scale);
        // +z toward the look, then the model (front toward -z) turned to face it, its body's back on the box's face
        poseStack.mulPose(Axis.YP.rotationDegrees(-Mth.lerp(partialTick, player.yRotO, player.getYRot())));
        poseStack.translate(0, (box[1] - LENS_BELOW_TOP) / 16, box[0] / 2.0 / 16);
        poseStack.mulPose(Axis.YP.rotationDegrees(180));
        poseStack.translate(-LENS_X / 16, -LENS_Y / 16, -BODY_BACK_Z / 16);
        int packedLight = event.getPackedLight();
        PartRenderer.solid(poseStack, event.getMultiBufferSource(), Partials.get("headlamp/body"), packedLight);
        DyeColor colour = Headlamps.colour(worn);
        int rgb = colour == null ? LightType.HEADLAMP.colour() : colour.getTextureDiffuseColor() & 0xFFFFFF;
        PartRenderer.lens(poseStack, event.getMultiBufferSource(), "headlamp/lens", rgb, Headlamps.isOn(worn) ? 1 : 0,
                packedLight);
        poseStack.popPose();
    }

    /** The box's width and height in pixels: the one Create picked for this player, else the common one. */
    private static int[] box(Player player) {
        if (!reflectionFailed) {
            try {
                if (boxes == null) {
                    Field field = CardboardArmorHandlerClient.class.getDeclaredField("BOXES_PLAYERS_ARE_HIDING_AS");
                    field.setAccessible(true);
                    boxes = field;
                }
                Object index = ((Cache<?, ?>) boxes.get(null)).getIfPresent(player.getUUID());
                if (index instanceof Integer i) {
                    // Create hides players as the styles that are not rare, in their order
                    List<PackageStyles.PackageStyle> styles = PackageStyles.STYLES.stream().filter(s -> !s.rare()).toList();
                    if (i >= 0 && i < styles.size()) {
                        return new int[] {styles.get(i).width(), styles.get(i).height()};
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                reflectionFailed = true;
                Lightworks.LOGGER.warn("Lightworks cannot tell which box a cardboard-clad player hides as; "
                        + "their headlamp sits on the usual one", e);
            }
        }
        return new int[] {FALLBACK_WIDTH, FALLBACK_HEIGHT};
    }
}
