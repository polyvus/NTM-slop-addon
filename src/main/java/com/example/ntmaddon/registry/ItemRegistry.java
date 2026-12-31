package com.example.ntmaddon.registry;

import com.example.ntmaddon.item.ItemDudDeliveryAmmo;
import com.example.ntmaddon.item.ItemStar;
import com.example.ntmaddon.item.ItemStarDetonator;
import com.example.ntmaddon.item.ItemWormholeWand;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;

public final class ItemRegistry {
    public static ItemDudDeliveryAmmo dudDeliveryAmmo;
    public static ItemStar star;
    public static ItemStarDetonator starDetonator;
    public static ItemWormholeWand wormholeWand;

    private ItemRegistry() { }

    public static void register() {
        dudDeliveryAmmo = new ItemDudDeliveryAmmo();
        GameRegistry.registerItem(dudDeliveryAmmo, "dud_delivery_ammo");
        star = new ItemStar();
        GameRegistry.registerItem(star, "star");
        wormholeWand = new ItemWormholeWand();
        GameRegistry.registerItem(wormholeWand, "wormhole_wand");
        if (Loader.isModLoaded("hbm")) {
            starDetonator = new ItemStarDetonator();
            GameRegistry.registerItem(starDetonator, "star_detonator");
        }
    }
}
