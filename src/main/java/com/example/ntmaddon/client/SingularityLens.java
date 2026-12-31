package com.example.ntmaddon.client;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/** The late pass renders one body at a time and reuses the bounded scene copies. */
final class SingularityLens {
    private final FloatBuffer model = BufferUtils.createFloatBuffer(16);
    private final FloatBuffer projection = BufferUtils.createFloatBuffer(16);
    private final IntBuffer viewport = BufferUtils.createIntBuffer(16);
    private int scene, rect, lens, terrain, depthRect;
    private static final SceneCopy COLOR = new SceneCopy(false);
    private static final SceneCopy DEPTH = new SceneCopy(true);
    private int maxSize;
    private int previousTexture = -1, previousDepth = -1, activeUnit, depthUnit;

    void init(int program) {
        scene = GL20.glGetUniformLocation(program, "scene");
        rect = GL20.glGetUniformLocation(program, "sceneRect");
        lens = GL20.glGetUniformLocation(program, "lens");
        terrain = GL20.glGetUniformLocation(program, "terrain");
        depthRect = GL20.glGetUniformLocation(program, "depthRect");
        maxSize = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
    }

    void capture(float extent) {
        capture(extent * (3.4F / 4.5F), 0, 10, false);
    }

    void captureStar(float radius, float reach) {
        capture(radius, reach, 32, false);
    }

    void captureWormhole(float radius) {
        capture(radius, 1.65F, 10, false);
    }

    void captureNova(float radius) {
        capture(radius * 1.18F, 1F, 16, true);
    }

    private void capture(float radius, float starReach, int minPixels, boolean nova) {
        // A zero-size rectangle leaves the original undistorted effect active.
        GL20.glUniform4f(rect, 0, 0, 0, 0);
        if (depthRect >= 0) GL20.glUniform4f(depthRect, 0, 0, 0, 0);
        if (scene < 0 || rect < 0 || lens < 0) return;
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, model);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, projection);
        GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        float w = clip(3);
        if (w <= 0 && !nova) return;
        float nx = w > 0 ? clip(0) / w : 0, ny = w > 0 ? clip(1) / w : 0;
        int vx = viewport.get(0), vy = viewport.get(1);
        int vw = viewport.get(2), vh = viewport.get(3);
        float cx = vx + (nx + 1) * vw * 0.5F;
        float cy = vy + (ny + 1) * vh * 0.5F;

        // Bound the projected billboard using its nearest clip W. A centered
        // billboard has constant W, even when the camera is very close.
        boolean inside = false;
        if (starReach > 0) {
            // Match the projected sphere in star.vert. No background is visible inside it.
            float a = model.get(12), b = model.get(13), c = model.get(14);
            float distanceSq = a * a + b * b + c * c;
            inside = distanceSq <= radius * radius * 1.001F;
            if (inside && !nova) return;
            radius *= starReach / (float) Math.sqrt(Math.max(0.001F, 1F - radius * radius / distanceSq));
        }
        float nearW = inside ? 0 : w - radius * inPlaneLength(3, 0);
        float rx = nearW > 0 ? 0.5F * vw * radius * inPlaneLength(0, nx) / nearW : Float.POSITIVE_INFINITY;
        float ry = nearW > 0 ? 0.5F * vh * radius * inPlaneLength(1, ny) / nearW : Float.POSITIVE_INFINITY;
        if (Math.max(rx, ry) < minPixels) return;
        int x = Math.max(vx, (int) Math.floor(cx - rx - 1));
        int y = Math.max(vy, (int) Math.floor(cy - ry - 1));
        int dx = Math.min(vx + vw, (int) Math.ceil(cx + rx + 1)) - x;
        int dy = Math.min(vy + vh, (int) Math.ceil(cy + ry + 1)) - y;
        if (dx <= 0 || dy <= 0 || dx > maxSize || dy > maxSize) return;
        // CopyTexSubImage cannot read a multisampled FBO directly.
        if (GL11.glGetInteger(GL13.GL_SAMPLE_BUFFERS) != 0 || GL11.glGetInteger(GL11.GL_READ_BUFFER) == GL11.GL_NONE) return;
        if (GLContext.getCapabilities().OpenGL30 && GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)
                != GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)) return;

        activeUnit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        if (!nova) {
            previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            COLOR.copy(x, y, dx, dy);
            GL20.glUniform1i(scene, activeUnit - GL13.GL_TEXTURE0);
            GL20.glUniform4f(rect, x, y, dx, dy);
            GL20.glUniform4f(lens, cx, cy, 1F / COLOR.width, 1F / COLOR.height);
        }
        if (terrain >= 0 && GL11.glGetInteger(GL11.GL_DEPTH_BITS) > 0) {
            depthUnit = activeUnit == GL13.GL_TEXTURE2 ? GL13.GL_TEXTURE0 : GL13.GL_TEXTURE2;
            GL13.glActiveTexture(depthUnit);
            try {
                previousDepth = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                DEPTH.copy(x, y, dx, dy);
                GL20.glUniform1i(terrain, depthUnit - GL13.GL_TEXTURE0);
                GL20.glUniform4f(depthRect, x, y, 1F / DEPTH.width, 1F / DEPTH.height);
            } finally {
                GL13.glActiveTexture(activeUnit);
            }
        }
    }

    private static final class SceneCopy {
        final boolean depth;
        int texture, width, height;

        SceneCopy(boolean depth) { this.depth = depth; }

        void copy(int x, int y, int dx, int dy) {
            if (texture == 0) {
                texture = GL11.glGenTextures();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
                int filter = depth ? GL11.GL_NEAREST : GL11.GL_LINEAR;
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            } else {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            }
            if (dx > width || dy > height) {
                width = Math.max(width, (dx + 127) & ~127);
                height = Math.max(height, (dy + 127) & ~127);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, depth ? GL14.GL_DEPTH_COMPONENT24 : GL11.GL_RGBA8,
                        width, height, 0, depth ? GL11.GL_DEPTH_COMPONENT : GL11.GL_RGBA,
                        depth ? GL11.GL_UNSIGNED_INT : GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            }
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, x, y, dx, dy);
        }

        void release() {
            if (texture != 0) GL11.glDeleteTextures(texture);
            texture = width = height = 0;
        }
    }

    private float clip(int row) {
        return projection.get(row) * model.get(12) + projection.get(row + 4) * model.get(13)
                + projection.get(row + 8) * model.get(14) + projection.get(row + 12);
    }

    // Project the clip-space displacement onto the same plane as singularity.vert.
    private float inPlaneLength(int row, float ndc) {
        float x = projection.get(row) - ndc * projection.get(3);
        float y = projection.get(row + 4) - ndc * projection.get(7);
        float z = projection.get(row + 8) - ndc * projection.get(11);
        float a = model.get(12), b = model.get(13), c = model.get(14) - 0.00001F;
        float dot = a * x + b * y + c * z;
        float normalSq = dot * dot / Math.max(1.0e-12F, a * a + b * b + c * c);
        return (float) Math.sqrt(Math.max(0, x * x + y * y + z * z - normalSq));
    }

    void restore() {
        if (previousDepth != -1) {
            GL13.glActiveTexture(depthUnit);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousDepth);
            GL13.glActiveTexture(activeUnit);
            previousDepth = -1;
        }
        if (previousTexture != -1) GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
        previousTexture = -1;
    }

    void release() {
        COLOR.release();
        DEPTH.release();
    }
}
