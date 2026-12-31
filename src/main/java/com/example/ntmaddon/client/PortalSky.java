package com.example.ntmaddon.client;

import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import static org.lwjgl.opengl.GL11.*;

/** Vanilla reads the camera's interpolated world position directly for the
 * sky horizon, biome color and moving clouds. Keep these changes local. */
final class PortalSky {
    static void render(Minecraft mc, double x, double y, double z, float partial, FloatBuffer fog) {
        EntityLivingBase view = mc.renderViewEntity;
        double px = view.posX, py = view.posY, pz = view.posZ;
        double ax = view.prevPosX, ay = view.prevPosY, az = view.prevPosZ;
        double lx = view.lastTickPosX, ly = view.lastTickPosY, lz = view.lastTickPosZ;
        glPushAttrib(GL_ALL_ATTRIB_BITS);
        glPushMatrix();
        try {
            view.posX = view.prevPosX = view.lastTickPosX = x;
            view.posY = view.prevPosY = view.lastTickPosY = y;
            view.posZ = view.prevPosZ = view.lastTickPosZ = z;
            // The vanilla sky mesh ends above the horizon. Its uncovered strip
            // must match the world's fogged clear color, including weather and dusk.
            glClearColor(fog.get(0), fog.get(1), fog.get(2), 1);
            glFog(GL_FOG_COLOR, fog);
            float far = mc.gameSettings.renderDistanceChunks * 16F;
            glFogi(GL_FOG_MODE, GL_LINEAR);
            glFogf(GL_FOG_START, 0);
            glFogf(GL_FOG_END, far * 0.8F);
            glEnable(GL_FOG);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            glDisable(GL_CULL_FACE);
            glDisable(GL_CLIP_PLANE0);
            glDisable(GL_ALPHA_TEST);
            glDepthMask(false);
            mc.renderGlobal.renderSky(partial);
            if (mc.gameSettings.shouldRenderClouds()) {
                glEnable(GL_TEXTURE_2D);
                glEnable(GL_ALPHA_TEST);
                glDepthMask(true);
                glFogf(GL_FOG_START, far * 0.75F);
                glFogf(GL_FOG_END, far);
                glEnable(GL_FOG);
                mc.renderGlobal.renderClouds(partial);
            }
        } finally {
            view.posX = px; view.posY = py; view.posZ = pz;
            view.prevPosX = ax; view.prevPosY = ay; view.prevPosZ = az;
            view.lastTickPosX = lx; view.lastTickPosY = ly; view.lastTickPosZ = lz;
            glMatrixMode(GL_MODELVIEW);
            glPopMatrix();
            glPopAttrib();
        }
    }
}
