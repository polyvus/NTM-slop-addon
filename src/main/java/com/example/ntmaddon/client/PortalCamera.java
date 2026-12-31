package com.example.ntmaddon.client;

import com.example.ntmaddon.entity.EntityWormhole;
import com.example.ntmaddon.entity.PortalTransit;
import com.example.ntmaddon.entity.PortalTurn;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

/** Keep the local movement sample across vanilla's position/rotation packet. */
public final class PortalCamera {
    private volatile PortalTransit pending;
    private static PortalTransit arrival;
    private static int arrivalTick;
    private EntityPlayer sampled;
    private int tick, waiting, reversingSince = -1;
    private double startX, startY, startZ;
    private float armYaw, prevArmYaw, armPitch, prevArmPitch;
    private double mx, my, mz, dx, dy, dz;
    private ViewStep correction;

    // S08 can acknowledge the previous step after the client has already
    // displayed the next one. Interpolate from the mapped local step and
    // retire its small lead over five ticks. Never send this pose to the
    // server or use it for collisions, movement or chunk membership.
    private static final class ViewStep {
        final EntityPlayer player;
        final int tick;
        final Vec3 start, end;
        private double x,y,z, lastX,lastY,lastZ, prevX,prevY,prevZ;
        private boolean rendering;

        ViewStep(EntityPlayer player, Vec3 start, Vec3 end) {
            this.player = player;
            this.tick = player.ticksExisted;
            this.start = start;
            this.end = end;
        }

        boolean begin(EntityPlayer p) {
            int age = p.ticksExisted-tick;
            if (player != p || age < 0 || age > 5 || !settling(p)) return false;
            Vec3 from = age == 0 ? start : end;
            double a = age == 0 ? 1 : (6-age)*0.2, b = (5-age)*0.2;
            x = p.posX; y = p.posY; z = p.posZ;
            lastX = p.lastTickPosX; lastY = p.lastTickPosY; lastZ = p.lastTickPosZ;
            prevX = p.prevPosX; prevY = p.prevPosY; prevZ = p.prevPosZ;
            p.lastTickPosX += a*from.xCoord; p.lastTickPosY += a*from.yCoord; p.lastTickPosZ += a*from.zCoord;
            p.prevPosX += a*from.xCoord; p.prevPosY += a*from.yCoord; p.prevPosZ += a*from.zCoord;
            p.posX += b*end.xCoord; p.posY += b*end.yCoord; p.posZ += b*end.zCoord;
            rendering = true;
            return true;
        }

        void restore() {
            if (!rendering) return;
            player.posX = x; player.posY = y; player.posZ = z;
            player.lastTickPosX = lastX; player.lastTickPosY = lastY; player.lastTickPosZ = lastZ;
            player.prevPosX = prevX; player.prevPosY = prevY; player.prevPosZ = prevZ;
            rendering = false;
        }
    }

    public void accept(PortalTransit packet) { pending = packet; }

    static boolean settling(EntityPlayer player) {
        return arrival != null && player != null && player.dimension == arrival.dimension
                && player.ticksExisted - arrivalTick >= 0 && player.ticksExisted - arrivalTick <= 30;
    }

    static boolean arriving(EntityWormhole mouth) {
        return arrival != null && arrival.mouth == mouth.getEntityId()
                && settling(Minecraft.getMinecraft().thePlayer);
    }

    static Vec3 back(EntityWormhole mouth) {
        return arrival != null && arrival.mouth == mouth.getEntityId() ? arrival.back : null;
    }

    @SubscribeEvent public void playerTick(TickEvent.PlayerTickEvent event) {
        if (!event.side.isClient() || event.player != Minecraft.getMinecraft().thePlayer) return;
        apply(event.player);
        if (event.phase == TickEvent.Phase.END) sample(event.player);
    }

    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        if (correction != null) correction.restore();
        if (event.phase == TickEvent.Phase.END) PortalVisibility.nearby(Minecraft.getMinecraft());
        if (player == null) {
            sampled = null;
            correction = null;
            pending = arrival = null;
            waiting = 0;
        } else {
            apply(player);
            if (arrival != null && arrival.back != null) {
                Entity entity = player.worldObj.getEntityByID(arrival.mouth);
                if (entity instanceof EntityWormhole) {
                    EntityWormhole mouth = (EntityWormhole) entity;
                    // Keep the crossing side until both ends of this frame's
                    // interpolation have cleared the portal.
                    double r = mouth.radius();
                    double distSq = mouth.getDistanceSq(player.posX, player.posY-r, player.posZ);
                    if (distSq < r*r || mouth.getDistanceSq(player.lastTickPosX, player.lastTickPosY-r, player.lastTickPosZ) < r*r) {
                        reversingSince = -1;
                    } else {
                        // Backing out triggers another server crossing. Preserve
                        // the inverse view until the correction arrives, with a
                        // short limit in case the return is blocked.
                        Vec3 back = arrival.back;
                        double side = (player.posX-mouth.posX)*back.xCoord
                                + (player.posY-mouth.centerY())*back.yCoord + (player.posZ-mouth.posZ)*back.zCoord;
                        if (reversingSince < 0) reversingSince = player.ticksExisted;
                        if (side <= 0 || distSq > (r+1.5)*(r+1.5) || player.ticksExisted-reversingSince >= 4)
                            arrival.back = null;
                    }
                } else if (!settling(player)) arrival.back = null;
            }
            if (event.phase == TickEvent.Phase.END && pending != null && ++waiting > 10) {
                pending = null;
                waiting = 0;
            }
        }
    }

    @SubscribeEvent public void frame(TickEvent.RenderTickEvent event) {
        if (correction != null) correction.restore();
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer p = mc.thePlayer;
        if (p == null || event.phase != TickEvent.Phase.START) return;
        apply(p);
        if (correction != null && (mc.renderViewEntity != p || !correction.begin(p))) correction = null;
    }

    void sample(EntityPlayer p) {
        sampled = p;
        tick = p.ticksExisted;
        if (p instanceof EntityPlayerSP) {
            EntityPlayerSP client = (EntityPlayerSP) p;
            armYaw = client.renderArmYaw - p.rotationYaw;
            prevArmYaw = client.prevRenderArmYaw - p.rotationYaw;
            armPitch = client.renderArmPitch - p.rotationPitch;
            prevArmPitch = client.prevRenderArmPitch - p.rotationPitch;
        }
        mx = p.motionX; my = p.motionY; mz = p.motionZ;
        startX = p.lastTickPosX; startY = p.lastTickPosY; startZ = p.lastTickPosZ;
        dx = p.posX - startX;
        dy = p.posY - startY;
        dz = p.posZ - startZ;
    }

    void apply(EntityPlayer p) {
        PortalTransit message = pending;
        if (message == null || p.dimension != message.dimension
                || Math.abs(p.posX - message.x) > 0.125 || Math.abs(p.posZ - message.z) > 0.125
                || Math.abs(p.boundingBox.minY - message.feet) > 0.125) return;
        pending = null;
        waiting = 0;
        arrival = message;
        reversingSince = -1;
        arrivalTick = p.ticksExisted;
        PortalTurn turn = message.turn;
        boolean recent = p == sampled && Math.abs(p.ticksExisted - tick) <= 2;
        // Player input is simulated locally. Server motion alone often has no
        // horizontal component for a sprinting or flying player.
        p.motionX = recent ? turn.x(mx,mz) : message.vx;
        p.motionY = recent ? my : message.vy;
        p.motionZ = recent ? turn.z(mx,mz) : message.vz;
        double lengthSq = dx*dx + dy*dy + dz*dz;
        double stepX = turn.x(dx,dz), stepZ = turn.z(dx,dz);
        correction = null;
        double fraction = recent && lengthSq < 16 ? 1 : 0;
        Entity entity = p.worldObj.getEntityByID(message.mouth);
        if (fraction > 0 && lengthSq > 1.0e-10 && entity instanceof EntityWormhole) {
            // Map the actual start of the sampled step through the same anchors
            // as travel(). A late correction may already be at that point.
            // Only interpolate the part of the step the server has confirmed.
            EntityWormhole exit = (EntityWormhole) entity;
            double x = startX - (exit.exitX() + 0.5), z = startZ - (exit.exitZ() + 0.5);
            double movedX = p.posX - exit.posX - turn.x(x,z);
            double movedY = p.posY - exit.posY - (startY - exit.exitY());
            double movedZ = p.posZ - exit.posZ - turn.z(x,z);
            double along = movedX*stepX + movedY*dy + movedZ*stepZ;
            fraction = Math.max(0, Math.min(1, along / lengthSq));
            double ex = stepX-movedX, ey = dy-movedY, ez = stepZ-movedZ;
            double errorSq = ex*ex + ey*ey + ez*ez;
            // Do not smooth large, unrelated or forward server corrections.
            if (along < lengthSq && errorSq > 1e-8 && errorSq <= Math.min(0.36, lengthSq*4.01)) {
                Vec3 from = Vec3.createVectorHelper(fraction*stepX-movedX, fraction*dy-movedY, fraction*stepZ-movedZ);
                correction = new ViewStep(p, from, Vec3.createVectorHelper(ex,ey,ez));
            }
        }
        p.prevPosX = p.lastTickPosX = p.posX - fraction*stepX;
        p.prevPosY = p.lastTickPosY = p.posY - fraction*dy;
        p.prevPosZ = p.lastTickPosZ = p.posZ - fraction*stepZ;
        // S08 has already applied the exit yaw and pitch. Reapplying a sampled
        // yaw would undo mouse input or apply the turn twice on a late packet.
        // ItemRenderer interpolates the arm separately. Carry its existing
        // sway across the camera correction, including wrapped yaw angles.
        if (p instanceof EntityPlayerSP) {
            EntityPlayerSP client = (EntityPlayerSP) p;
            client.renderArmYaw = p.rotationYaw + (recent ? armYaw : 0);
            client.prevRenderArmYaw = p.rotationYaw + (recent ? prevArmYaw : 0);
            client.renderArmPitch = p.rotationPitch + (recent ? armPitch : 0);
            client.prevRenderArmPitch = p.rotationPitch + (recent ? prevArmPitch : 0);
        }
        p.prevRotationYaw = p.rotationYaw;
        p.prevRotationPitch = p.rotationPitch;
        p.prevRotationYawHead = p.rotationYawHead = p.rotationYaw;
        p.renderYawOffset += turn.degrees;
        p.prevRenderYawOffset += turn.degrees;
        sample(p);
    }
}
