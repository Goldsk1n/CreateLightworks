package com.goldskinmc.lightworks.light;

import com.goldskinmc.lightworks.Lightworks;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.nio.ByteBuffer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * A copy of the depth buffer as it is once block entities are drawn and before translucent blocks are, for the late pass
 * ({@link LateBeams}). Some shader packs (Complementary, Bliss) leave glass and water in the final depth buffer, so beams
 * drawn after them were cut off behind every pane and below every water surface, where the usual beam, drawn with block
 * entities, shows through. Tested against this copy instead, they do again. The copy has the main depth texture's own
 * format (Iris picks it per pack), so the depth can be copied either way with a plain blit.
 * <p>
 * Iris draws the first-person hand inside the level, so it is in the pack's finished picture before the late pass but not
 * in this copy, and beams behind the hand were drawn over it (Tristan, Discord, Dec 3). So under a shader pack the final
 * depth is copied too, and after this copy goes back the hand's depths are written over it from there
 * ({@link #stampHand}): packs draw the hand into depths below {@code HandLimit} (0.56, the test packs themselves use),
 * where the world lies only within about a tenth of a block of the eye.
 * <p>
 * Nostalgia draws the world at 75% of the screen's resolution by default (its TAAU Ratio) into the lower left corner of
 * its buffers and scales it up only for the final picture, so both depths cover that corner alone: beams showed through
 * walls, and under water the places where pillars cut a beam drifted beside them (Puggo, Discord, and the owner, Dec 3).
 * Both copies are stretched to the whole screen first ({@link #unscaleFinal}), at the fraction the client config
 * {@code shaderPacksWithScaledResolution} names for the pack.
 */
final class SolidDepth {
    /** The depth before translucent blocks, which the beams test against. */
    private static final Copy SOLID = new Copy("solid");
    /** The pack's final depth, hand included, for {@link #stampHand}. */
    private static final Copy FINAL = new Copy("final");
    @Nullable
    private static ShaderInstance handShader;
    /** Set once drawing the hand's depth failed: the beams then go over the hand, as before. */
    private static boolean handBroken;

    private SolidDepth() {
    }

    /** Loads the shader that writes the hand's depth back ({@code shaders/core/hand_depth}). */
    static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(Lightworks.MOD_ID, "hand_depth"), DefaultVertexFormat.POSITION),
                shader -> handShader = shader);
    }

    /** Copies the main depth buffer now, in the middle of drawing the level; whatever was bound stays bound. */
    static void take(RenderTarget main) {
        SOLID.take(main);
    }

    /** Copies the finished picture's depth, the hand included, before {@link #putBack} replaces it. */
    static void takeHand(RenderTarget main) {
        if (!handBroken) {
            FINAL.take(main);
        }
    }

    /**
     * For a pack that draws the world at a fraction of the screen's resolution into the lower left corner of its buffers
     * and scales it up afterwards (Nostalgia, 0.75 by default): stretches the final depth over the whole main depth
     * buffer, so it lies under the finished picture as it does under every other pack. Before anything is tested
     * against it; {@link #putBack} stretches the solid copy the same way. Leaves the main target bound for drawing.
     */
    static void unscaleFinal(RenderTarget main, float scale) {
        if (scale >= 1) {
            return;
        }
        FINAL.take(main);
        if (FINAL.taken && !FINAL.broken && main.width == FINAL.width && main.height == FINAL.height) {
            blit(FINAL, main, scale);
        }
        FINAL.taken = false;
        main.bindWrite(false);
    }

    /**
     * Puts this frame's copy into the main depth buffer, which Minecraft clears before the hand anyway, stretched from
     * the pack's {@code scale} of the screen ({@link #unscaleFinal}); false when there is none. Leaves the main target
     * bound for drawing.
     */
    static boolean putBack(RenderTarget main, float scale) {
        boolean put = SOLID.taken && !SOLID.broken && main.width == SOLID.width && main.height == SOLID.height;
        SOLID.taken = false;
        if (put) {
            blit(SOLID, main, scale);
        }
        main.bindWrite(false);
        return put;
    }

    /** Copies a copy's depth over the main target's, from its lower left {@code scale} of each side to all of it. */
    private static void blit(Copy from, RenderTarget main, float scale) {
        int width = scale >= 1 ? from.width : Math.max(1, Math.round(from.width * scale));
        int height = scale >= 1 ? from.height : Math.max(1, Math.round(from.height * scale));
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.framebuffer);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
        GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, main.width, main.height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, 0);
    }

    /**
     * Writes the hand's depths from the final copy into the main depth buffer, so beams behind the hand stop at it. One
     * quad over the screen, colour off, depth always written where the copy holds the hand and nowhere else.
     */
    static void stampHand(RenderTarget main) {
        boolean have = FINAL.taken && !FINAL.broken && main.width == FINAL.width && main.height == FINAL.height;
        FINAL.taken = false;
        ShaderInstance shader = handShader;
        if (!have || shader == null || handBroken) {
            return;
        }
        try {
            main.bindWrite(false);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, FINAL.texture);
            RenderSystem.colorMask(false, false, false, false);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_ALWAYS);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            BufferBuilder quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            quad.addVertex(-1, -1, 0);
            quad.addVertex(1, -1, 0);
            quad.addVertex(1, 1, 0);
            quad.addVertex(-1, 1, 0);
            BufferUploader.drawWithShader(quad.buildOrThrow());
        } catch (RuntimeException e) {
            handBroken = true;
            Lightworks.LOGGER.warn("Lightworks: could not keep the hand in front of beams under the shader pack", e);
        } finally {
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.enableCull();
        }
    }

    /** One copy of the depth buffer, in a framebuffer of its own. */
    private static final class Copy {
        private final String name;
        private int framebuffer = -1;
        private int texture = -1;
        private int width;
        private int height;
        private int format;
        /** Whether a copy was taken this frame. */
        private boolean taken;
        /** Set when the copy cannot be made here. */
        private boolean broken;

        Copy(String name) {
            this.name = name;
        }

        void take(RenderTarget main) {
            taken = false;
            if (broken || main.getDepthTextureId() <= 0) {
                return;
            }
            int drawBefore = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int readBefore = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            try {
                if (!ready(main)) {
                    return;
                }
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
                GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
                taken = true;
            } finally {
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readBefore);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawBefore);
            }
        }

        /** Makes the copy's framebuffer match the main target's size and depth format. */
        private boolean ready(RenderTarget main) {
            int textureBefore = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            try {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, main.getDepthTextureId());
                int mainFormat = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
                if (framebuffer >= 0 && main.width == width && main.height == height && mainFormat == format) {
                    return true;
                }
                release();
                width = main.width;
                height = main.height;
                format = mainFormat;
                boolean stencil = format == GL30.GL_DEPTH24_STENCIL8 || format == GL30.GL_DEPTH32F_STENCIL8;
                texture = GL11.glGenTextures();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
                int type = format == GL30.GL_DEPTH24_STENCIL8 ? GL30.GL_UNSIGNED_INT_24_8
                        : format == GL30.GL_DEPTH32F_STENCIL8 ? GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV : GL11.GL_FLOAT;
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, width, height, 0,
                        stencil ? GL30.GL_DEPTH_STENCIL : GL11.GL_DEPTH_COMPONENT, type, (ByteBuffer) null);
                framebuffer = GL30.glGenFramebuffers();
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,
                        stencil ? GL30.GL_DEPTH_STENCIL_ATTACHMENT : GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, texture, 0);
                GL11.glDrawBuffer(GL11.GL_NONE);
                GL11.glReadBuffer(GL11.GL_NONE);
                int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
                if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                    Lightworks.LOGGER.warn("Lightworks: no {} copy of the depth buffer (format {}, status {}); beams drawn "
                            + "after the shader pack {}", name, Integer.toHexString(format), Integer.toHexString(status),
                            this == SOLID ? "stop at glass and water" : "go over the hand");
                    release();
                    broken = true;
                    return false;
                }
                return true;
            } finally {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureBefore);
            }
        }

        private void release() {
            if (framebuffer >= 0) {
                GL30.glDeleteFramebuffers(framebuffer);
                framebuffer = -1;
            }
            if (texture >= 0) {
                GL11.glDeleteTextures(texture);
                texture = -1;
            }
        }
    }
}
