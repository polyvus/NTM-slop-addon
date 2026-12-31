package com.example.ntmaddon.client;

import com.example.ntmaddon.entity.EntityWormhole;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;

/** EntityCulling tests against the main camera only. Use its short visibility
 * exemption for objects near a crossing and objects in the remote frustum. */
final class PortalVisibility {
    private static Method timeout;
    static {
        try {
            timeout = Class.forName("dev.tr7zw.entityculling.access.Cullable").getMethod("setTimeout");
        } catch (ReflectiveOperationException absent) { /* optional */ }
    }

    static void visible(Object object) {
        if (timeout == null || !timeout.getDeclaringClass().isInstance(object)) return;
        try {
            timeout.invoke(object);
        } catch (ReflectiveOperationException incompatible) {
            timeout = null;
        }
    }

    static void nearby(Minecraft mc) {
        if (timeout == null || mc.theWorld == null || mc.renderViewEntity == null) return;
        for (Object value : mc.theWorld.loadedEntityList) {
            if (!(value instanceof EntityWormhole)) continue;
            EntityWormhole portal = (EntityWormhole) value;
            visible(portal);
            if (portal.getDistanceSqToEntity(mc.renderViewEntity) > 1024) continue;
            for (Object near : mc.theWorld.getEntitiesWithinAABBExcludingEntity(portal,
                    portal.boundingBox.expand(4,4,4))) visible((Entity) near);
        }
    }
}
