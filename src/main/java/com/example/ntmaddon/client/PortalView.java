package com.example.ntmaddon.client;

import com.example.ntmaddon.entity.EntityWormhole;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import net.minecraft.util.AxisAlignedBB;
import org.lwjgl.BufferUtils;
import org.lwjgl.util.vector.Matrix4f;
import static org.lwjgl.opengl.GL11.*;

/** A separate view for each recursion level. Never overwrite Minecraft's shared frustum. */
final class PortalView {
    private final FloatBuffer buffer = BufferUtils.createFloatBuffer(16);
    private final Matrix4f view = new Matrix4f(), projection = new Matrix4f(), inverse = new Matrix4f();
    private final double[] planes = new double[24];
    private final DoubleBuffer tangent = BufferUtils.createDoubleBuffer(4);
    private double originX, originY, originZ, openingRadius;
    double eyeX, eyeY, eyeZ, distance, diskRadius;
    private boolean clip;

    void capture(double x, double y, double z, double radius, boolean returning) {
        originX = x; originY = y; originZ = z;
        diskRadius = openingRadius = radius;
        buffer.clear();
        glGetFloat(GL_MODELVIEW_MATRIX, buffer);
        view.load(buffer);
        Matrix4f.invert(view, inverse);
        // Translation is already relative to the center of the exit. Inverting
        // the complete transform also accounts for bobbing and third-person view.
        eyeX = x + inverse.m30;
        eyeY = y + inverse.m31;
        eyeZ = z + inverse.m32;
        distance = Math.sqrt(inverse.m30*inverse.m30 + inverse.m31*inverse.m31 + inverse.m32*inverse.m32);
        clip = !returning && distance > radius + 0.001;
        if (clip) {
            tangent.put(0, -inverse.m30/distance).put(1, -inverse.m31/distance)
                    .put(2, -inverse.m32/distance).put(3, radius);
        }

        buffer.clear();
        glGetFloat(GL_PROJECTION_MATRIX, buffer);
        projection.load(buffer);
        Matrix4f.mul(projection, view, projection);
        buffer.clear();
        projection.store(buffer);
        for (int i = 0; i < 6; i++) {
            int sign = (i & 1) == 0 ? 1 : -1;
            for (int j = 0; j < 4; j++)
                planes[4*i+j] = buffer.get(4*j+3) + sign*buffer.get(4*j+i/2);
        }
    }

    // On a staircase the eye rises abruptly just as it approaches the
    // opening. Use the sphere's apparent outline instead of the smaller
    // centre disk, blending back to the normal disk at the crossing.
    void stairOpening() {
        double r = openingRadius;
        if (distance <= r) return;
        double depth = Math.sqrt(Math.max(distance*distance - r*r, r*r + (distance-r)*(distance-r)));
        diskRadius = r*distance/depth;
    }

    void skyRotation() {
        view.m30 = view.m31 = view.m32 = 0;
        buffer.clear();
        view.store(buffer);
        buffer.flip();
        glLoadMatrix(buffer);
    }

    void clipForeground() {
        // Once inside, the camera can look back out through the entry side.
        // Clipping at the old tangent would slice away the entire return view.
        if (clip) {
            glClipPlane(GL_CLIP_PLANE0, tangent);
            glEnable(GL_CLIP_PLANE0);
        } else glDisable(GL_CLIP_PLANE0);
    }

    boolean sees(EntityWormhole mouth) {
        if (!isBoundingBoxInFrustum(mouth.boundingBox)) return false;
        if (!clip) return true;
        // A child inside the camera frustum can still be completely outside
        // the disk. Intersect its bounding sphere with the projected cone.
        double x = mouth.posX-eyeX, y = mouth.centerY()-eyeY, z = mouth.posZ-eyeZ;
        double along = x*tangent.get(0) + y*tangent.get(1) + z*tangent.get(2);
        double r = mouth.radius();
        if (along + r < distance - openingRadius) return false;
        double perpendicularSq = x*x + y*y + z*z - along*along;
        double limit = along*diskRadius + r*Math.sqrt(distance*distance + diskRadius*diskRadius);
        return limit >= 0 && perpendicularSq*distance*distance <= limit*limit;
    }

    boolean isBoundingBoxInFrustum(AxisAlignedBB box) {
        for (int i = 0; i < 24; i += 4) {
            double a = planes[i], b = planes[i+1], c = planes[i+2];
            if (a*((a < 0 ? box.minX : box.maxX)-originX)
                    + b*((b < 0 ? box.minY : box.maxY)-originY)
                    + c*((c < 0 ? box.minZ : box.maxZ)-originZ) + planes[i+3] < 0) return false;
        }
        return true;
    }
}
