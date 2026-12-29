package com.example.ntmaddon.client;

import com.example.ntmaddon.NTMAddon;
import com.example.ntmaddon.entity.EntityStar;
import com.example.ntmaddon.entity.StarType;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

public final class RenderStar extends CelestialRenderer {
    private static int program = -1;
    private static int timeLocation, typeLocation, radiusLocation, pulseLocation, novaLocation;
    private static final SingularityLens LENS = new SingularityLens();
    private final ResourceLocation[] sprites = new ResourceLocation[StarType.values().length];

    public RenderStar() {
        for (StarType type : StarType.values()) {
            sprites[type.ordinal()] = new ResourceLocation(NTMAddon.MOD_ID, "textures/items/" + type.key + ".png");
        }
    }

    static void release() {
        LENS.release();
        if (program > 0) GL20.glDeleteProgram(program);
        program = -1;
    }

    @Override public void doRender(Entity entity, double x, double y, double z, float yaw, float partialTicks) {
        if (program == -1) {
            program = loadShader("star");
            if (program > 0) {
                timeLocation = GL20.glGetUniformLocation(program, "time");
                typeLocation = GL20.glGetUniformLocation(program, "starType");
                radiusLocation = GL20.glGetUniformLocation(program, "radius");
                pulseLocation = GL20.glGetUniformLocation(program, "pulsar");
                novaLocation = GL20.glGetUniformLocation(program, "nova");
                LENS.init(program);
            }
        }
        EntityStar star = (EntityStar) entity;
        StarType type = star.getType();
        if (program > 0) submit(entity, x, y + type.radius(), z, partialTicks);
        else renderSprite(type, x, y + type.radius(), z, visualRadius(star, partialTicks));
    }

    private static float visualRadius(EntityStar star, float partialTicks) {
        float radius = star.getType().radius();
        if (!star.isSupernova()) return radius;
        float age = Math.max(0, star.novaAge() + partialTicks);
        float expansion = Math.min(1F, age / (EntityStar.NOVA_TICKS * 0.80F));
        return radius + (star.novaRadius() - radius) * expansion;
    }

    @Override protected void renderEffect(Entity entity, float partialTicks) {
        EntityStar star = (EntityStar) entity;
        StarType type = star.getType();
        GL20.glUseProgram(program);
        GL20.glUniform1i(typeLocation, type.ordinal());
        float radius = visualRadius(star, partialTicks);
        GL20.glUniform1f(radiusLocation, radius);
        GL20.glUniform1f(timeLocation, (entity.ticksExisted + partialTicks) * 0.05F + (entity.getEntityId() & 255));
        if (star.isSupernova()) {
            GL20.glUniform1f(novaLocation, Math.max(0.001F, (star.novaAge() + partialTicks) / EntityStar.NOVA_TICKS));
            try {
                LENS.captureNova(radius);
                quad(1F);
            } finally {
                LENS.restore();
            }
            return;
        }
        GL20.glUniform1f(novaLocation, 0F);
        if (type == StarType.NEUTRON_STAR) {
            double angle = (star.rotationTick() + partialTicks) * Math.PI / EntityStar.PULSE_TICKS;
            float cos = (float) Math.cos(angle);
            float pulse = (float) Math.pow(cos * cos, 6);
            GL20.glUniform4f(pulseLocation, 0.8F * cos, 0.6F, 0.8F * (float) Math.sin(angle), pulse);
        }
        try {
            float reach = type == StarType.RED_DWARF ? 1.85F : type == StarType.BROWN_DWARF ? 1.36F : 1.60F;
            LENS.captureStar(radius, reach);
            quad(1F);
        } finally {
            LENS.restore();
        }
        if (type == StarType.NEUTRON_STAR) {
            // Two narrow strips in one draw. The vertex shader projects each from its magnetic pole.
            GL11.glBegin(GL11.GL_QUADS);
            for (int pole = -1; pole <= 1; pole += 2) {
                GL11.glVertex3f(-1, -1, pole);
                GL11.glVertex3f( 1, -1, pole);
                GL11.glVertex3f( 1,  1, pole);
                GL11.glVertex3f(-1,  1, pole);
            }
            GL11.glEnd();
        }
    }

    // The icons are snapshots of the same shader. Use them on clients without GLSL.
    private void renderSprite(StarType type, double x, double y, double z, float radius) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(x, y, z);
            GL11.glRotatef(-renderManager.playerViewY, 0, 1, 0);
            GL11.glRotatef(renderManager.playerViewX, 1, 0, 0);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(false);
            GL11.glColor4f(1, 1, 1, 1);
            bindTexture(sprites[type.ordinal()]);
            float r = radius * 1.28F;
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glTexCoord2f(0, 1); GL11.glVertex2f(-r, -r);
            GL11.glTexCoord2f(1, 1); GL11.glVertex2f( r, -r);
            GL11.glTexCoord2f(1, 0); GL11.glVertex2f( r,  r);
            GL11.glTexCoord2f(0, 0); GL11.glVertex2f(-r,  r);
            GL11.glEnd();
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }
}
