package com.example.ntmaddon.item;

import com.example.ntmaddon.entity.EntityWormhole;
import com.example.ntmaddon.entity.PortalTransit;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.*;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;
import java.util.concurrent.ArrayBlockingQueue;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

public final class WormholeScroll implements IMessage, IMessageHandler<WormholeScroll, IMessage> {
    private static SimpleNetworkWrapper channel;
    private static final ArrayBlockingQueue<WormholeScroll> pending = new ArrayBlockingQueue<WormholeScroll>(128);
    private int direction, slot;
    private EntityPlayerMP player;

    public static void register() {
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("ntma_radius");
        channel.registerMessage(WormholeScroll.class, WormholeScroll.class, 0, Side.SERVER);
        channel.registerMessage(PortalTransit.class, PortalTransit.class, 1, Side.CLIENT);
        FMLCommonHandler.instance().bus().register(new WormholeScroll());
    }

    public static void sendTransit(PortalTransit message, EntityPlayerMP player) {
        channel.sendTo(message, player);
    }

    public static void send(int wheel, int slot) {
        WormholeScroll change = new WormholeScroll();
        change.direction = Integer.signum(wheel);
        change.slot = slot;
        channel.sendToServer(change);
    }

    @Override public void toBytes(ByteBuf out) { out.writeByte(direction).writeByte(slot); }
    @Override public void fromBytes(ByteBuf in) { direction = in.readByte(); slot = in.readByte(); }

    @Override public IMessage onMessage(WormholeScroll change, MessageContext context) {
        change.player = context.getServerHandler().playerEntity;
        if (change.direction == 1 || change.direction == -1) pending.offer(change);
        return null;
    }

    @SubscribeEvent public void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        for (int i = pending.size(); i > 0; i--) {
            WormholeScroll request = pending.poll();
            if (request != null) request.apply();
        }
    }

    private void apply() {
        if (player.isDead || player.inventory.currentItem != slot || player.openContainer != player.inventoryContainer) return;
        ItemStack wand = player.getHeldItem();
        if (wand == null || !(wand.getItem() instanceof ItemWormholeWand)) return;
        // Pick the actual sphere, not the corners of its entity bounding box.
        Vec3 eye = Vec3.createVectorHelper(player.posX, player.posY + player.getEyeHeight(), player.posZ);
        Vec3 look = player.getLook(1);
        double reach = 12;
        // 1.7.10 mutates the start vector while walking block boundaries.
        MovingObjectPosition wall = player.worldObj.rayTraceBlocks(eye.addVector(0,0,0), eye.addVector(look.xCoord * reach,
                look.yCoord * reach, look.zCoord * reach));
        if (wall != null) reach = eye.distanceTo(wall.hitVec);
        EntityWormhole target = null;
        for (Object value : player.worldObj.getEntitiesWithinAABB(EntityWormhole.class, player.boundingBox.expand(23, 23, 23))) {
            EntityWormhole mouth = (EntityWormhole) value;
            if (mouth.isDead) continue;
            Vec3 delta = Vec3.createVectorHelper(mouth.posX - eye.xCoord, mouth.centerY() - eye.yCoord, mouth.posZ - eye.zCoord);
            double forward = delta.dotProduct(look);
            double chord = mouth.radius() * mouth.radius() - delta.dotProduct(delta) + forward * forward;
            if (chord < 0 || forward + Math.sqrt(chord) < 0) continue;
            double near = Math.max(0, forward - Math.sqrt(chord));
            if (near <= reach) {
                reach = near;
                target = mouth;
            }
        }
        if (target == null) {
            ItemWormholeWand.setRadius(wand, player, ItemWormholeWand.steps(ItemWormholeWand.radius(wand)) + direction);
        } else if (!target.adjust(player, wand, direction)) {
            ItemWormholeWand.tell(player, "resize");
        }
    }
}
