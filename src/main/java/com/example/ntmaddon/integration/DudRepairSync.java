package com.example.ntmaddon.integration;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.World;

public final class DudRepairSync {
    private static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel("ntm_dud_fix");
    private static boolean registered;

    private DudRepairSync() { }

    public static void register() {
        if (registered) return;
        CHANNEL.registerMessage(DudRepairMessageHandler.class, DudRepairMessage.class, 0, Side.CLIENT);
        registered = true;
    }

    public static void send(World world, int x, int y, int z, boolean repaired, int facing) {
        CHANNEL.sendToAllAround(new DudRepairMessage(world.provider.dimensionId, x, y, z, repaired, facing),
                new NetworkRegistry.TargetPoint(world.provider.dimensionId, x + 0.5D, y + 0.5D, z + 0.5D, 128.0D));
    }

    public static void sendToPlayer(World world, int x, int y, int z, boolean repaired, int facing, EntityPlayerMP player) {
        CHANNEL.sendTo(new DudRepairMessage(world.provider.dimensionId, x, y, z, repaired, facing), player);
    }
}
