package com.example.ntmaddon.client;

import com.example.ntmaddon.entity.EntityWormhole;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.init.Blocks;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.util.glu.GLU;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL14.GL_DEPTH_COMPONENT24;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;

/** Cache six views of the terrain around an exit. Never re-enter Minecraft's world renderer. */
final class WormholeView {
    private static final int SIZE = 256, LOCAL_RANGE = 16;
    private static final Map<Integer, WormholeView> CACHE = new LinkedHashMap<Integer, WormholeView>(16, 0.75F, true);
    private static long lastBuild = Long.MIN_VALUE;
    private int texture;
    private long refresh;
    private byte[] blocks;

    static int get(EntityWormhole mouth) {
        if (!GLContext.getCapabilities().OpenGL30) return 0;
        World world = mouth.worldObj;
        long tick = world.getTotalWorldTime();
        int key = mouth.getEntityId();
        WormholeView view = CACHE.get(key);
        if (lastBuild == tick || (view != null && tick < view.refresh)) return view == null ? 0 : view.texture;
        if (view == null) {
            if (CACHE.size() >= 12) {
                WormholeView oldest = CACHE.values().iterator().next();
                if (oldest.refresh > tick) return 0;
                CACHE.values().remove(oldest);
                glDeleteTextures(oldest.texture);
            }
            view = new WormholeView();
            CACHE.put(key, view);
        }
        lastBuild = tick;
        view.refresh = tick + 60;
        int x = mouth.exitX(), y = mouth.exitY() + 1, z = mouth.exitZ();
        int r = LOCAL_RANGE;
        byte[] data;
        if (terrainLoaded(world, x, z, r)) {
            data = EntityWormhole.snapshot(world, x, y, z, r);
        } else {
            // Keep the most recent view if the player just walked out of chunk range.
            if (view.blocks != null) return view.texture;
            data = mouth.view();
            r = EntityWormhole.VIEW_RANGE;
        }
        if (data != null && !Arrays.equals(data, view.blocks)) {
            view.blocks = data;
            view.update(data, r);
        }
        return view.texture;
    }

    private static boolean terrainLoaded(World world, int x, int z, int range) {
        // In 1.7.10 the client reports chunkExists even for its blank placeholder.
        for (int cx = (x - range) >> 4; cx <= (x + range) >> 4; cx++) {
            for (int cz = (z - range) >> 4; cz <= (z + range) >> 4; cz++) {
                net.minecraft.world.chunk.Chunk chunk = world.getChunkFromChunkCoords(cx, cz);
                if (!chunk.isChunkLoaded || chunk.isEmpty()) return false;
            }
        }
        return true;
    }

    static void release() {
        for (WormholeView view : CACHE.values()) if (view.texture != 0) glDeleteTextures(view.texture);
        CACHE.clear();
        lastBuild = Long.MIN_VALUE;
    }

    private void update(byte[] data, int range) {
        int atlas = Minecraft.getMinecraft().getTextureManager().getTexture(TextureMap.locationBlocksTexture).getGlTextureId();
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int oldDepth = glGetInteger(GL_RENDERBUFFER_BINDING), program = glGetInteger(GL_CURRENT_PROGRAM);
        int fbo = glGenFramebuffers(), depth = glGenRenderbuffers(), mesh = glGenLists(1);
        glPushAttrib(GL_ALL_ATTRIB_BITS);
        glMatrixMode(GL_PROJECTION);
        glPushMatrix();
        glMatrixMode(GL_MODELVIEW);
        glPushMatrix();
        try {
            glUseProgram(0);
            glActiveTexture(GL_TEXTURE1);
            glDisable(GL_TEXTURE_2D);
            glActiveTexture(GL_TEXTURE0);
            glEnable(GL_TEXTURE_2D);
            glBindTexture(GL_TEXTURE_2D, atlas);
            glTexEnvi(GL_TEXTURE_ENV, GL_TEXTURE_ENV_MODE, GL_MODULATE);
            glDisable(GL_FOG);
            glDisable(GL_LIGHTING);
            glDisable(GL_BLEND);
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_CULL_FACE);
            glEnable(GL_DEPTH_TEST);
            glDepthMask(true);
            glColorMask(true, true, true, true);
            glEnable(GL_ALPHA_TEST);
            glAlphaFunc(GL_GREATER, 0.1F);
            glClearColor(0, 0, 0, 0);
            glViewport(0, 0, SIZE, SIZE);

            glNewList(mesh, GL_COMPILE);
            glBegin(GL_QUADS);
            try {
                terrain(data, range);
            } finally {
                glEnd();
                glEndList();
            }
            if (texture == 0) texture = glGenTextures();
            glBindTexture(GL_TEXTURE_CUBE_MAP, texture);
            glTexParameteri(GL_TEXTURE_CUBE_MAP, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
            glTexParameteri(GL_TEXTURE_CUBE_MAP, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_CUBE_MAP, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_CUBE_MAP, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_CUBE_MAP, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_EDGE);
            glBindFramebuffer(GL_FRAMEBUFFER, fbo);
            glBindRenderbuffer(GL_RENDERBUFFER, depth);
            glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, SIZE, SIZE);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth);
            glMatrixMode(GL_PROJECTION);
            glLoadIdentity();
            glFrustum(-0.1, 0.1, -0.1, 0.1, 0.1, 64);
            glMatrixMode(GL_MODELVIEW);
            for (int face = 0; face < 6; face++) {
                int target = GL_TEXTURE_CUBE_MAP_POSITIVE_X + face;
                glTexImage2D(target, 0, GL_RGBA8, SIZE, SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, target, texture, 0);
                if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                    glDeleteTextures(texture);
                    texture = 0;
                    return;
                }
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                glLoadIdentity();
                int sign = (face & 1) == 0 ? 1 : -1;
                int axis = face / 2;
                GLU.gluLookAt(0, 0, 0, axis == 0 ? sign : 0, axis == 1 ? sign : 0, axis == 2 ? sign : 0,
                        0, axis == 1 ? 0 : -1, axis == 1 ? sign : 0);
                glCallList(mesh);
            }
            glGenerateMipmap(GL_TEXTURE_CUBE_MAP);
        } finally {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            glBindRenderbuffer(GL_RENDERBUFFER, oldDepth);
            glDeleteRenderbuffers(depth);
            glDeleteFramebuffers(fbo);
            glDeleteLists(mesh, 1);
            glMatrixMode(GL_MODELVIEW);
            glPopMatrix();
            glMatrixMode(GL_PROJECTION);
            glPopMatrix();
            glUseProgram(program);
            glPopAttrib();
        }
    }

    private static int blockId(byte[] data, int i) {
        return ((data[i] & 255) << 4) | ((data[i + 1] & 255) >> 4);
    }

    // Only emit faces visible from the center. The sample layout runs Y, then X, then Z.
    private static void terrain(byte[] data, int r) {
        int step = 2 * (2 * r + 1), slice = step * (2 * r + 1);
        int i = 0;
        for (int z = -r; z <= r; z++) for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++, i += 2) {
            int id = blockId(data, i);
            if (id == 0) continue;
            boolean fx = x != 0 && blockId(data, i - Integer.signum(x) * step) == 0;
            boolean fy = y != 0 && blockId(data, i - Integer.signum(y) * 2) == 0;
            boolean fz = z != 0 && blockId(data, i - Integer.signum(z) * slice) == 0;
            if (!fx && !fy && !fz) continue;
            Block block = Block.getBlockById(id);
            if (block == null) continue;
            int meta = data[i + 1] & 15;
            if (fx) face(block, meta, x < 0 ? 5 : 4, x, y, z);
            if (fy) face(block, meta, y < 0 ? 1 : 0, x, y, z);
            if (fz) face(block, meta, z < 0 ? 3 : 2, x, y, z);
        }
    }

    private static void face(Block block, int meta, int side, float x, float y, float z) {
        IIcon icon;
        int rgb;
        try {
            icon = block.getIcon(side, meta);
            rgb = block == Blocks.grass && side != 1 ? 0xFFFFFF : block.getRenderColor(meta);
        } catch (RuntimeException unsupported) {
            // Some modded models require a tile entity to resolve their texture.
            return;
        }
        if (icon == null) return;
        float shade = (side == 1 ? 1F : side == 0 ? 0.53F : side < 4 ? 0.82F : 0.69F) / 255F;
        if (block.getMaterial() == Material.water) rgb = 0x528FDF;
        glColor3f(((rgb >> 16) & 255) * shade, ((rgb >> 8) & 255) * shade, (rgb & 255) * shade);
        int axis = side / 2;
        float offset = (side & 1) == 0 ? -0.5F : 0.5F;
        if (axis == 0) y += offset;
        if (axis == 1) z += offset;
        if (axis == 2) x += offset;
        for (int k = 0; k < 4; k++) {
            float u = k == 1 || k == 2 ? 0.5F : -0.5F, v = k < 2 ? 0.5F : -0.5F;
            glTexCoord2f(u < 0 ? icon.getMinU() : icon.getMaxU(), v > 0 ? icon.getMinV() : icon.getMaxV());
            glVertex3f(axis == 2 ? x : x + u, axis == 0 ? y : y + v, axis == 0 ? z - v : axis == 2 ? z + u : z);
        }
    }
}
