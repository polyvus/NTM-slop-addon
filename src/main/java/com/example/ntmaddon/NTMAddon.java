package com.example.ntmaddon;

import com.example.ntmaddon.command.CommandDudFlareFail;
import com.example.ntmaddon.command.CommandRemoveBlackHoles;
import com.example.ntmaddon.integration.SingularityIntegration;
import com.example.ntmaddon.proxy.CommonProxy;
import com.example.ntmaddon.integration.DudRepairIntegration;
import com.example.ntmaddon.integration.DudDeliveryIntegration;
import com.example.ntmaddon.registry.BlockRegistry;
import com.example.ntmaddon.registry.EntityRegistry;
import com.example.ntmaddon.registry.ItemRegistry;
import com.example.ntmaddon.registry.TileEntityRegistry;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

@Mod(modid = NTMAddon.MOD_ID, name = NTMAddon.NAME, version = NTMAddon.VERSION,
        dependencies = "required-after:Forge@[10.13.4.1614,);after:hbm")
public final class NTMAddon {
    public static final String MOD_ID = "ntm_addon";
    public static final String NAME = "NTM Addon";
    public static final String VERSION = "@VERSION@";
    public static final String CLIENT_PROXY = "com.example.ntmaddon.proxy.ClientProxy";
    public static final String COMMON_PROXY = "com.example.ntmaddon.proxy.CommonProxy";

    @Mod.Instance(MOD_ID)
    public static NTMAddon instance;

    @SidedProxy(clientSide = CLIENT_PROXY, serverSide = COMMON_PROXY)
    public static CommonProxy proxy;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        ItemRegistry.register();
        BlockRegistry.register();
        TileEntityRegistry.register();
        EntityRegistry.register();
        cpw.mods.fml.common.network.NetworkRegistry.INSTANCE.registerGuiHandler(this, proxy);
        com.example.ntmaddon.item.WormholeScroll.register();
        com.example.ntmaddon.entity.WormholeChunks.register();
        proxy.preInit();
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        DudRepairIntegration.init();
        DudDeliveryIntegration.init();
        SingularityIntegration.init();
        proxy.init();
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        if (DudRepairIntegration.getDudBlock() != null) event.registerServerCommand(new CommandDudFlareFail());
        if (SingularityIntegration.blackHole != null) event.registerServerCommand(new CommandRemoveBlackHoles());
    }
}
