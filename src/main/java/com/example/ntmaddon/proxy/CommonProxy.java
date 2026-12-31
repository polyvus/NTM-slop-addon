package com.example.ntmaddon.proxy;

import cpw.mods.fml.common.network.IGuiHandler;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import com.example.ntmaddon.item.RadiusContainer;

public class CommonProxy implements IGuiHandler {
    public Object getServerGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        return id == 0 ? new RadiusContainer(player) : null;
    }
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        return null;
    }
    public void transit(com.example.ntmaddon.entity.PortalTransit message) { }
    public void preInit() { }
    public void init() { }
}
