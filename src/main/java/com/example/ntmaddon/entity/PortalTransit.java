package com.example.ntmaddon.entity;

import com.example.ntmaddon.NTMAddon;
import cpw.mods.fml.common.network.simpleimpl.*;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.Vec3;

/** Sent immediately after the vanilla player correction, which zeroes client velocity. */
public final class PortalTransit implements IMessage, IMessageHandler<PortalTransit, IMessage> {
    public int dimension, mouth;
    public PortalTurn turn;
    public double x, feet, z, vx, vy, vz;
    public Vec3 back;

    public static void send(EntityPlayerMP p, EntityWormhole exit, PortalTurn turn, Vec3 back) {
        PortalTransit message = new PortalTransit();
        message.dimension = p.dimension;
        message.mouth = exit.getEntityId();
        message.turn = turn;
        message.x = p.posX;
        message.feet = p.boundingBox.minY;
        message.z = p.posZ;
        message.vx = p.motionX;
        message.vy = p.motionY;
        message.vz = p.motionZ;
        message.back = back;
        com.example.ntmaddon.item.WormholeScroll.sendTransit(message, p);
    }

    public void toBytes(ByteBuf out) {
        out.writeInt(dimension).writeInt(mouth).writeByte(turn.ordinal());
        out.writeDouble(x).writeDouble(feet).writeDouble(z);
        out.writeDouble(vx).writeDouble(vy).writeDouble(vz);
        out.writeBoolean(back != null);
        if (back != null) out.writeDouble(back.xCoord).writeDouble(back.yCoord).writeDouble(back.zCoord);
    }

    public void fromBytes(ByteBuf in) {
        dimension = in.readInt();
        mouth = in.readInt();
        turn = PortalTurn.of(in.readByte());
        x = in.readDouble(); feet = in.readDouble(); z = in.readDouble();
        vx = in.readDouble(); vy = in.readDouble(); vz = in.readDouble();
        back = in.readBoolean() ? Vec3.createVectorHelper(in.readDouble(), in.readDouble(), in.readDouble()) : null;
    }

    public IMessage onMessage(PortalTransit message, MessageContext context) {
        NTMAddon.proxy.transit(message);
        return null;
    }
}
