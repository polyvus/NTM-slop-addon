package com.example.ntmaddon.proxy;

import com.example.ntmaddon.client.RenderRepairedDud;
import com.example.ntmaddon.client.RenderDudDeliveryPlane;
import com.example.ntmaddon.client.RenderDudPayload;
import com.example.ntmaddon.client.RenderFixedDudItem;
import com.example.ntmaddon.client.DudRepairOverlay;
import com.example.ntmaddon.client.DudFlareReload;
import com.example.ntmaddon.client.CelestialRenderer;
import com.example.ntmaddon.client.RenderStar;
import com.example.ntmaddon.client.RenderWormhole;
import com.example.ntmaddon.entity.EntityWormhole;
import com.example.ntmaddon.client.StarEffects;
import com.example.ntmaddon.entity.EntityStar;
import com.example.ntmaddon.entity.EntityDudDeliveryPlane;
import com.example.ntmaddon.entity.EntityDudPayload;
import com.example.ntmaddon.registry.BlockRegistry;
import com.example.ntmaddon.registry.ItemRegistry;
import com.example.ntmaddon.integration.RepairedDudTileEntity;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.client.registry.RenderingRegistry;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.client.IItemRenderer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.creativetab.CreativeTabs;

public class ClientProxy extends CommonProxy {
    @Override public Object getClientGuiElement(int id, net.minecraft.entity.player.EntityPlayer player,
                                                net.minecraft.world.World world, int x, int y, int z) {
        return id == 0 ? new com.example.ntmaddon.client.RadiusScreen(player) : null;
    }

    private static void assignCreativeTabs() {
        ItemRegistry.star.setCreativeTab(CreativeTabs.tabMisc);
        ItemRegistry.wormholeWand.setCreativeTab(CreativeTabs.tabMisc);
        if (!cpw.mods.fml.common.Loader.isModLoaded("hbm")) return;
        try {
            Class<?> tabs = Class.forName("com.hbm.main.MainRegistry");
            BlockRegistry.repairedDud.setCreativeTab((CreativeTabs) tabs.getField("nukeTab").get(null));
            ItemRegistry.dudDeliveryAmmo.setCreativeTab((CreativeTabs) tabs.getField("weaponTab").get(null));
            ItemRegistry.star.setCreativeTab((CreativeTabs) tabs.getField("controlTab").get(null));
            ItemRegistry.wormholeWand.setCreativeTab(ItemRegistry.star.getCreativeTab());
            ItemRegistry.starDetonator.setCreativeTab(ItemRegistry.star.getCreativeTab());
        } catch (ReflectiveOperationException ex) {
            cpw.mods.fml.common.FMLLog.warning("[NTM Addon] Cannot resolve HBM creative tabs: %s", ex);
        }
    }

    private static void registerStarDetonator() {
        if (ItemRegistry.starDetonator == null) return;
        try {
            Item laser = (Item) Class.forName("com.hbm.items.ModItems").getField("detonator_laser").get(null);
            IItemRenderer renderer = MinecraftForgeClient.getItemRenderer(new ItemStack(laser),
                    IItemRenderer.ItemRenderType.EQUIPPED_FIRST_PERSON);
            if (renderer == null) renderer = (IItemRenderer) Class.forName("com.hbm.render.item.ItemRenderDetonatorLaser")
                    .getConstructor().newInstance();
            MinecraftForgeClient.registerItemRenderer(ItemRegistry.starDetonator, renderer);
        } catch (ReflectiveOperationException ex) {
            cpw.mods.fml.common.FMLLog.warning("[NTM Addon] Laser Detonator renderer unavailable: %s", ex);
        }
    }

    private final com.example.ntmaddon.client.PortalCamera camera = new com.example.ntmaddon.client.PortalCamera();

    @Override public void transit(com.example.ntmaddon.entity.PortalTransit message) {
        camera.accept(message);
    }

    @Override
    public void preInit() {
        FMLCommonHandler.instance().bus().register(camera);
        super.preInit();
        // Register renderers and client-only handlers here.
        try {
            Class<?> dudTileEntity = Class.forName("com.hbm.tileentity.bomb.TileEntityCrashedBomb");
            ClientRegistry.bindTileEntitySpecialRenderer((Class<? extends TileEntity>) dudTileEntity, new RenderRepairedDud());
        } catch (ClassNotFoundException absent) {
            // HBM is optional.
        }
        ClientRegistry.bindTileEntitySpecialRenderer(RepairedDudTileEntity.class, new RenderRepairedDud());
        RenderingRegistry.registerEntityRenderingHandler(EntityDudDeliveryPlane.class,
                new RenderDudDeliveryPlane());
        RenderingRegistry.registerEntityRenderingHandler(EntityDudPayload.class,
                new RenderDudPayload());
        MinecraftForge.EVENT_BUS.register(new DudRepairOverlay());
        MinecraftForge.EVENT_BUS.register(new com.example.ntmaddon.client.WandControls());
        StarEffects effects = new StarEffects();
        MinecraftForge.EVENT_BUS.register(effects);
        FMLCommonHandler.instance().bus().register(effects);
        RenderingRegistry.registerEntityRenderingHandler(EntityStar.class, new RenderStar());
        RenderingRegistry.registerEntityRenderingHandler(EntityWormhole.class, new RenderWormhole());
    }

    @Override
    public void init() {
        assignCreativeTabs();
        registerStarDetonator();
        CelestialRenderer.register();
        MinecraftForge.EVENT_BUS.register(new DudFlareReload());
        if (BlockRegistry.repairedDud != null) {
            net.minecraft.item.Item fixedDud = net.minecraft.item.Item.getItemFromBlock(BlockRegistry.repairedDud);
            if (fixedDud != null) MinecraftForgeClient.registerItemRenderer(fixedDud, new RenderFixedDudItem());
        }
    }
}
