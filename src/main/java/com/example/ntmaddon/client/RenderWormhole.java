package com.example.ntmaddon.client;

import com.example.ntmaddon.entity.EntityWormhole;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.Vec3;
import org.lwjgl.util.glu.Sphere;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL20.*;

public final class RenderWormhole extends CelestialRenderer {
    private static final SingularityLens LENS = new SingularityLens();
    private static int program = -1;
    private static int diskRadius, nestedView, returnSide, rotation, liveImage, liveSize, exit, mapped, radius, sky, time, daylight;

    static void release() {
        WormholeView.release();
        LiveWormholeView.release();
        LENS.release();
        if (program > 0) glDeleteProgram(program);
        program = -1;
    }

    @Override public void doRender(Entity entity, double x, double y, double z, float yaw, float partialTicks) {
        if (program == -1) {
            program = loadShader("wormhole");
            if (program > 0) {
                LENS.init(program);
                diskRadius = glGetUniformLocation(program, "diskRadius");
                nestedView = glGetUniformLocation(program, "nestedView");
                returnSide = glGetUniformLocation(program, "returnSide");
                rotation = glGetUniformLocation(program, "rotation");
                liveImage = glGetUniformLocation(program, "liveImage");
                liveSize = glGetUniformLocation(program, "liveSize");
                exit = glGetUniformLocation(program, "exitView");
                mapped = glGetUniformLocation(program, "mapped");
                radius = glGetUniformLocation(program, "radius");
                sky = glGetUniformLocation(program, "sky");
                time = glGetUniformLocation(program, "time");
                daylight = glGetUniformLocation(program, "daylight");
            }
        }
        float size = ((EntityWormhole) entity).radius();
        // Use the immutable block center relative to the same interpolated eye
        // as the world. The entity renderer may supply a stale interpolated pose.
        x = entity.posX - net.minecraft.client.renderer.entity.RenderManager.renderPosX;
        y = entity.posY + size - net.minecraft.client.renderer.entity.RenderManager.renderPosY;
        z = entity.posZ - net.minecraft.client.renderer.entity.RenderManager.renderPosZ;
        if (program > 0) {
            submit(entity, x, y, z, partialTicks);
            return;
        }
        // Keep the passage visible even when the HBM shader loader is disabled.
        glPushAttrib(GL_ENABLE_BIT | GL_DEPTH_BUFFER_BIT | GL_COLOR_BUFFER_BIT | GL_CURRENT_BIT);
        glPushMatrix();
        try {
            glTranslated(x, y, z);
            glDisable(GL_LIGHTING);
            glDisable(GL_TEXTURE_2D);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            glColor4f(0.13F, 0.79F, 0.82F, 0.48F);
            new Sphere().draw(size, 32, 24);
        } finally {
            glPopMatrix();
            glPopAttrib();
        }
    }

    @Override protected void renderEffect(Entity entity, float partialTicks) {
        EntityWormhole mouth = (EntityWormhole) entity;
        Vec3 color = mouth.worldObj.getSkyColor(Minecraft.getMinecraft().renderViewEntity, partialTicks);
        boolean nested = LiveWormholeView.active();
        int image = LiveWormholeView.draw(this, mouth, partialTicks);
        // A static cubemap has no camera parallax. Never paste it over the
        // new world during the brief handoff, even on a cold first crossing.
        if (image == 0 && PortalCamera.arriving(mouth)) return;
        int view = image == 0 ? WormholeView.get(mouth) : 0;
        int active = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE2);
        int priorImage = glGetInteger(GL_TEXTURE_BINDING_2D);
        glBindTexture(GL_TEXTURE_2D, image);
        glActiveTexture(GL_TEXTURE3);
        int previous = glGetInteger(GL_TEXTURE_BINDING_CUBE_MAP);
        try {
            glBindTexture(GL_TEXTURE_CUBE_MAP, view);
            glActiveTexture(GL_TEXTURE0);
            glUseProgram(program);
            glUniform1i(nestedView, nested ? 1 : 0);
            glUniform1i(liveImage, 2);
            Minecraft mc = Minecraft.getMinecraft();
            glUniform2f(liveSize, image == 0 ? 0 : mc.displayWidth, mc.displayHeight);
            glUniform1i(exit, 3);
            glUniform1i(mapped, view != 0 ? 1 : 0);
            glUniform1f(radius, mouth.radius());
            glUniform1f(diskRadius, image == 0 ? mouth.radius() : LiveWormholeView.diskRadius());
            Vec3 back = nested ? null : PortalCamera.back(mouth);
            if (back == null) glUniform3f(returnSide, 0,0,0);
            else glUniform3f(returnSide, (float)back.xCoord, (float)back.yCoord, (float)back.zCoord);
            glUniform2f(rotation, (float)mouth.turn().x(1,0), (float)mouth.turn().z(1,0));
            glUniform3f(sky, (float) color.xCoord, (float) color.yCoord, (float) color.zCoord);
            glUniform1f(daylight, mouth.worldObj.getSunBrightness(partialTicks));
            glUniform1f(time, (entity.ticksExisted + partialTicks) * 0.05F);
            LENS.captureWormhole(mouth.radius());
            quad(1F);
        } finally {
            LENS.restore();
            glActiveTexture(GL_TEXTURE3);
            glBindTexture(GL_TEXTURE_CUBE_MAP, previous);
            glActiveTexture(GL_TEXTURE2);
            glBindTexture(GL_TEXTURE_2D, priorImage);
            glActiveTexture(active);
        }
    }
}
