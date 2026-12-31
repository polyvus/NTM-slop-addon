package com.example.ntmaddon.client;

import com.example.ntmaddon.entity.EntityWormhole;
import com.example.ntmaddon.entity.PortalTurn;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.lwjgl.opengl.GLContext;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;

/** Replay compiled chunk geometry with the original camera basis translated to the exit. */
final class LiveWormholeView {
    private static final PortalView[] views = { new PortalView(), new PortalView(), new PortalView(), new PortalView() };
    private static final java.nio.FloatBuffer fog = org.lwjgl.BufferUtils.createFloatBuffer(16);
    private static final List<EntityWormhole> mouths = new ArrayList<EntityWormhole>();
    private static boolean prepared;
    private static final ExitTerrain terrain = new ExitTerrain();
    // A child never samples the texture its parent is currently drawing into.
    private static final Framebuffer[] targets = new Framebuffer[views.length];
    private static int depth, remaining;
    private static float yawOffset;
    static boolean active() { return depth != 0; }
    static float diskRadius() { return (float)views[depth].diskRadius; }

    static void beginFrame(float partial) {
        prepared = false;
        mouths.clear();
        terrain.discardIdle();
        Minecraft mc = Minecraft.getMinecraft();
        if (!PortalCamera.settling(mc.thePlayer)) return;
        double x = RenderManager.renderPosX, y = RenderManager.renderPosY, z = RenderManager.renderPosZ;
        WorldRenderer[] grid = ReflectionHelper.getPrivateValue(RenderGlobal.class, mc.renderGlobal, "worldRenderers", "field_72765_l");
        if (grid == null || !terrain.missingAtArrival(grid,x,y,z)) return;
        glPushAttrib(GL_ALL_ATTRIB_BITS);
        glActiveTexture(GL_TEXTURE1);
        glMatrixMode(GL_TEXTURE);
        glPushMatrix();
        glMatrixMode(GL_MODELVIEW);
        glActiveTexture(GL_TEXTURE0);
        try {
            glEnable(GL_DEPTH_TEST);
            glDepthMask(true);
            glEnable(GL_TEXTURE_2D);
            glDisable(GL_LIGHTING);
            mc.entityRenderer.enableLightmap(partial);
            mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
            glShadeModel(Minecraft.isAmbientOcclusionEnabled() ? GL_SMOOTH : GL_FLAT);
            drawSections(x,y,z,0);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            drawSections(x,y,z,1);
        } finally {
            mc.entityRenderer.disableLightmap(partial);
            glActiveTexture(GL_TEXTURE1);
            glMatrixMode(GL_TEXTURE);
            glPopMatrix();
            glMatrixMode(GL_MODELVIEW);
            glActiveTexture(GL_TEXTURE0);
            glPopAttrib();
        }
    }

    private static void drawSections(double x, double y, double z, int pass) {
        for (WorldRenderer chunk : terrain.visible) {
            if (chunk.skipRenderPass[pass]) continue;
            boolean wasVisible = chunk.isInFrustum;
            chunk.isInFrustum = true;
            int list;
            try { list = chunk.getGLCallListForPass(pass); }
            finally { chunk.isInFrustum = wasVisible; }
            if (list < 0) continue;
            glPushMatrix();
            glTranslated(chunk.posXMinus - x, chunk.posYMinus - y, chunk.posZMinus - z);
            glCallList(list);
            glPopMatrix();
        }
    }

    static void release() {
        mouths.clear();
        prepared = false;
        terrain.release();
        for (int i = 0; i < targets.length; i++) {
            if (targets[i] != null) targets[i].deleteFramebuffer();
            targets[i] = null;
        }
    }

    static int draw(RenderWormhole renderer, EntityWormhole mouth, float partial) {
        Minecraft mc = Minecraft.getMinecraft();
        if (depth == 0) remaining = 6;
        if (depth >= targets.length || remaining-- <= 0 || !GLContext.getCapabilities().OpenGL30 || !OpenGlHelper.isFramebufferEnabled()) return 0;
        if (!prepared) {
            // All linked mouths share the world's sky. Capture vanilla's final
            // fog color once, before a nested pass can change the GL state.
            glGetFloat(GL_FOG_COLOR, fog);
            for (Object value : mc.theWorld.loadedEntityList) {
                if (value instanceof EntityWormhole && !((EntityWormhole) value).isDead)
                    mouths.add((EntityWormhole) value);
            }
            prepared = true;
        }
        int rings = ExitTerrain.loaded(mouth, Math.min(12, Math.max(3, mc.gameSettings.renderDistanceChunks)));
        boolean arriving = PortalCamera.arriving(mouth);
        if (rings < 1 && !arriving) return 0;
        WorldRenderer[] chunks = ReflectionHelper.getPrivateValue(RenderGlobal.class, mc.renderGlobal, "worldRenderers", "field_72765_l");
        if (chunks == null) return 0;
        double x = mouth.exitX() + 0.5, y = mouth.exitY() + mouth.radius(), z = mouth.exitZ() + 0.5;
        int old = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int program = glGetInteger(GL_CURRENT_PROGRAM);
        int rb = glGetInteger(GL_RENDERBUFFER_BINDING);
        float brightnessX = OpenGlHelper.lastBrightnessX, brightnessY = OpenGlHelper.lastBrightnessY;
        int level = depth++;
        Framebuffer target = targets[level];
        float previousYaw = yawOffset;
        yawOffset += mouth.turn().degrees;
        glPushAttrib(GL_ALL_ATTRIB_BITS);
        glMatrixMode(GL_MODELVIEW);
        glPushMatrix();
        try {
            glRotatef(mouth.turn().degrees, 0,1,0);
            glDisable(GL_CLIP_PLANE0);
            glUseProgram(0);
            glActiveTexture(GL_TEXTURE0);
            if (target == null || target.framebufferWidth != mc.displayWidth || target.framebufferHeight != mc.displayHeight) {
                if (target != null) target.deleteFramebuffer();
                targets[level] = target = new Framebuffer(mc.displayWidth, mc.displayHeight, true);
            }
            target.bindFramebuffer(true);
            glDisable(GL_SCISSOR_TEST);
            glDepthMask(true);
            glColorMask(true,true,true,true);
            glEnable(GL_TEXTURE_2D);
            glEnable(GL_CULL_FACE);
            glEnable(GL_ALPHA_TEST);
            glAlphaFunc(GL_GREATER,0.1F);
            glDisable(GL_BLEND);
            glDisable(GL_FOG);
            glDisable(GL_LIGHTING);
            glColor4f(1,1,1,1);
            PortalView visible = views[level];
            visible.capture(x,y,z,mouth.radius(),level == 0 && PortalCamera.back(mouth) != null);
            if (mouth.turn() == PortalTurn.ALIGNED && mouth.exitY() != mouth.posY) visible.stairOpening();
            glPushMatrix();
            try {
                visible.skyRotation();
                PortalSky.render(mc, visible.eyeX, visible.eyeY, visible.eyeZ, partial, fog);
            } finally { glPopMatrix(); }
            glDisable(GL_FOG);
            glDisable(GL_BLEND);
            glEnable(GL_TEXTURE_2D);
            glDepthMask(true);
            glColor4f(1,1,1,1);
            // A translation that looks back through its own entrance shows the
            // same player one room ahead, even while crossing this pair.
            EntityWormhole loop = mouth.turn() == PortalTurn.ALIGNED && visible.sees(mouth) ? mouth : null;
            visible.clipForeground();
            if (rings >= 1) rings = terrain.prepare(mouth, chunks, visible, rings);
            if (rings < 1) {
                if (!arriving || !terrain.returnView(mouth, visible)) return 0;
                rings = 1;
            } else if (level == 0 && visible.distance < mouth.radius() + 12) {
                terrain.warmEntry(mouth);
            }

            // Match vanilla's smooth block lighting and fade the last complete ring
            // of terrain into the sky instead of exposing absent chunk faces.
            float end = Math.min(mc.gameSettings.renderDistanceChunks * 16F,
                    rings * 16F + (float) visible.distance);
            glFog(GL_FOG_COLOR, fog);
            glFogi(GL_FOG_MODE, GL_LINEAR);
            glFogf(GL_FOG_START, end * 0.75F);
            glFogf(GL_FOG_END, end);
            glEnable(GL_FOG);
            glActiveTexture(GL_TEXTURE1);
            glMatrixMode(GL_TEXTURE);
            glPushMatrix();
            glMatrixMode(GL_MODELVIEW);
            glActiveTexture(GL_TEXTURE0);
            try {
                for (int pass = 0; pass <= 1; pass++) {
                    glDepthMask(pass == 0);
                    if (pass == 1) {
                        glEnable(GL_BLEND);
                        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                    } else glDisable(GL_BLEND);
                    mc.entityRenderer.enableLightmap(partial);
                    glActiveTexture(GL_TEXTURE0);
                    glEnable(GL_TEXTURE_2D);
                    glTexEnvi(GL_TEXTURE_ENV, GL_TEXTURE_ENV_MODE, GL_MODULATE);
                    mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
                    glShadeModel(Minecraft.isAmbientOcclusionEnabled() ? GL_SMOOTH : GL_FLAT);
                    drawSections(x,y,z,pass);
                    glShadeModel(GL_FLAT);
                    glDepthMask(true);
                    renderObjects(mc, visible, loop, x,y,z, partial, pass);
                }
            } finally {
                mc.entityRenderer.disableLightmap(partial);
                glActiveTexture(GL_TEXTURE1);
                glMatrixMode(GL_TEXTURE);
                glPopMatrix();
                glMatrixMode(GL_MODELVIEW);
                glActiveTexture(GL_TEXTURE0);
            }
            // Complete the parent geometry before children reuse the terrain lists.
            glDisable(GL_CLIP_PLANE0);
            glDisable(GL_FOG);
            nested(renderer, mouth, visible, x,y,z, partial);
            return target.framebufferTexture;
        } finally {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, old);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            glBindRenderbuffer(GL_RENDERBUFFER, rb);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, brightnessX, brightnessY);
            glUseProgram(program);
            glMatrixMode(GL_MODELVIEW);
            glPopMatrix();
            glPopAttrib();
            yawOffset = previousYaw;
            depth--;
        }
    }

    private static void nested(RenderWormhole renderer, EntityWormhole source, PortalView frustum,
                               double x, double y, double z, float partial) {
        if (remaining <= 0 || depth >= targets.length) return;
        final double eyeX = frustum.eyeX, eyeY = frustum.eyeY, eyeZ = frustum.eyeZ;
        List<EntityWormhole> children = new ArrayList<EntityWormhole>();
        for (EntityWormhole child : mouths) {
            if (child.isDead || !frustum.sees(child)) continue;
            // Do not immediately render the exact surface we are looking out of.
            if (child.getDistanceSq(x, source.exitY(), z) < 0.01) continue;
            children.add(child);
        }
        Collections.sort(children, new Comparator<EntityWormhole>() {
            public int compare(EntityWormhole a, EntityWormhole b) {
                return Double.compare(b.getDistanceSq(eyeX,eyeY,eyeZ), a.getDistanceSq(eyeX,eyeY,eyeZ));
            }
        });
        // Reserve one live view per visible sibling before any of them can
        // spend the remaining passes on their own descendants. Draw far to near.
        int count = Math.min(children.size(), remaining);
        remaining -= count;
        for (int i = children.size() - count; i < children.size(); i++) {
            EntityWormhole child = children.get(i);
            remaining++;
            renderer.draw(child,child.posX-x,child.centerY()-y,child.posZ-z,partial);
        }
    }

    private static void renderObjects(Minecraft mc, PortalView visible, EntityWormhole loop,
                                       double x, double y, double z, float t, int pass) {
        TileEntityRendererDispatcher tiles = TileEntityRendererDispatcher.instance;
        double oldX = TileEntityRendererDispatcher.staticPlayerX, oldY = TileEntityRendererDispatcher.staticPlayerY,
                oldZ = TileEntityRendererDispatcher.staticPlayerZ;
        double viewX = tiles.field_147560_j, viewY = tiles.field_147561_k, viewZ = tiles.field_147558_l;
        RenderManager manager = RenderManager.instance;
        double rx = RenderManager.renderPosX, ry = RenderManager.renderPosY, rz = RenderManager.renderPosZ;
        double mx = manager.viewerPosX, my = manager.viewerPosY, mz = manager.viewerPosZ;
        float oldYaw = manager.playerViewY;
        int previous = MinecraftForgeClient.getRenderPass();
        glPushAttrib(GL_ALL_ATTRIB_BITS);
        glPushMatrix();
        try {
            ForgeHooksClient.setRenderPass(pass);
            RenderHelper.enableStandardItemLighting();
            // The modelview already includes the translation to the entrance. Use
            // the exit center as render origin and the virtual eye for distance tests.
            TileEntityRendererDispatcher.staticPlayerX = x;
            TileEntityRendererDispatcher.staticPlayerY = y;
            TileEntityRendererDispatcher.staticPlayerZ = z;
            tiles.field_147560_j = visible.eyeX;
            tiles.field_147561_k = visible.eyeY;
            tiles.field_147558_l = visible.eyeZ;
            RenderManager.renderPosX = x; RenderManager.renderPosY = y; RenderManager.renderPosZ = z;
            manager.viewerPosX = tiles.field_147560_j;
            manager.viewerPosY = tiles.field_147561_k;
            manager.viewerPosZ = tiles.field_147558_l;
            manager.playerViewY = oldYaw + yawOffset;
            entities(mc,visible,loop,x,y,z,t,pass);
            for (TileEntity tile : terrain.tiles) {
                if (tile.isInvalid() || !tile.shouldRenderInPass(pass) || !tiles.hasSpecialRenderer(tile)
                        || !visible.isBoundingBoxInFrustum(tile.getRenderBoundingBox())) continue;
                PortalVisibility.visible(tile);
                tiles.renderTileEntity(tile, t);
            }
        } finally {
            RenderManager.renderPosX = rx; RenderManager.renderPosY = ry; RenderManager.renderPosZ = rz;
            manager.viewerPosX = mx; manager.viewerPosY = my; manager.viewerPosZ = mz;
            manager.playerViewY = oldYaw;
            TileEntityRendererDispatcher.staticPlayerX = oldX;
            TileEntityRendererDispatcher.staticPlayerY = oldY;
            TileEntityRendererDispatcher.staticPlayerZ = oldZ;
            tiles.field_147560_j = viewX;
            tiles.field_147561_k = viewY;
            tiles.field_147558_l = viewZ;
            ForgeHooksClient.setRenderPass(previous);
            glMatrixMode(GL_MODELVIEW);
            glPopMatrix();
            glPopAttrib();
        }
    }

    // Client and remote players have different eye offsets in 1.7. Test the
    // interpolated body from feet to head against each sphere in every pass.
    private static boolean crossing(Minecraft mc, Entity player, EntityWormhole loop, double x, double y, double z) {
        double bottom = player.boundingBox.minY + (y - player.posY);
        double top = player.boundingBox.maxY + (y - player.posY);
        for (EntityWormhole mouth : mouths) {
            if (loop != null && player == mc.thePlayer && (mouth == loop
                    || mouth.getDistanceSq(loop.exitX()+0.5, loop.exitY(), loop.exitZ()+0.5) < 0.01)) continue;
            double r = mouth.radius();
            double closest = Math.max(bottom, Math.min(top, mouth.centerY()));
            if (mouth.getDistanceSq(x, closest - r, z) <= r*r) return true;
            if (player == mc.thePlayer && PortalCamera.back(mouth) != null) return true;
        }
        return false;
    }

    private static void entities(Minecraft mc, PortalView visible, EntityWormhole loop,
                                       double x, double y, double z, float t, int pass) {
        for (Object value : mc.theWorld.loadedEntityList) {
            Entity e = (Entity) value;
            if (e.isDead || e instanceof EntityWormhole || !e.shouldRenderInPass(pass)) continue;
            RenderManager manager = RenderManager.instance;
            double d = e.getDistanceSq(manager.viewerPosX,manager.viewerPosY,manager.viewerPosZ);
            if (d < 0.09 && e == mc.renderViewEntity) continue;
            if (d > 144 && !e.isInRangeToRenderDist(Math.min(d, e.getDistanceSq(x,y,z)))) continue;
            if (d > 9 && !e.ignoreFrustumCheck && !visible.isBoundingBoxInFrustum(e.boundingBox)) continue;
            double ex = e.lastTickPosX + (e.posX - e.lastTickPosX) * t;
            double ey = e.lastTickPosY + (e.posY - e.lastTickPosY) * t;
            double ez = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * t;
            if (e instanceof EntityPlayer && crossing(mc, e, loop, ex, ey, ez)) continue;
            PortalVisibility.visible(e);
            int light = e.getBrightnessForRender(t);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,
                    light & 65535, light >> 16);
            glColor4f(1,1,1,1);
            manager.renderEntityWithPosYaw(e, ex - x, ey - y, ez - z,
                    e.prevRotationYaw + (e.rotationYaw - e.prevRotationYaw) * t, t);
        }
    }
}
