package com.example.ntmaddon.item;

import com.example.ntmaddon.integration.DudDeliveryIntegration;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.util.List;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/** Four metadata variants of 26 mm flare ammo carrying repaired dud payloads. */
public class ItemDudDeliveryAmmo extends Item {
    private static final String[] NAMES = {"balefire", "conventional", "nuke", "salted"};

    public ItemDudDeliveryAmmo() {
        setHasSubtypes(true);
        setMaxDamage(0);
        setMaxStackSize(16);
        setUnlocalizedName("ntm_addon.dud_delivery_flare");
        setTextureName("ntm_addon:ammo_dud_delivery");
    }

    @Override public String getUnlocalizedName(ItemStack stack) {
        int meta = stack.getItemDamage() & 3;
        return super.getUnlocalizedName() + "." + NAMES[meta];
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void getSubItems(Item item, CreativeTabs tab, List list) {
        // HBM populates the shared tab list first. NEI can also request this item alone.
        int index = list.size();
        if (tab == getCreativeTab()) {
            for (int i = index - 1; i >= 0; i--) {
                if (DudDeliveryIntegration.isStandardFlare((ItemStack) list.get(i))) {
                    index = i + 1;
                    break;
                }
            }
        }
        for (int meta = 0; meta < 4; meta++) list.add(index++, new ItemStack(item, 1, meta));
    }
}
