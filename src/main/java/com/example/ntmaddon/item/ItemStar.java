package com.example.ntmaddon.item;

import com.example.ntmaddon.NTMAddon;
import com.example.ntmaddon.entity.EntityStar;
import com.example.ntmaddon.entity.StarType;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.util.List;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Facing;
import net.minecraft.util.IIcon;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

public final class ItemStar extends Item {
    @SideOnly(Side.CLIENT) private IIcon[] icons;

    public ItemStar() {
        setHasSubtypes(true);
        setMaxDamage(0);
        setMaxStackSize(1);
        setUnlocalizedName(NTMAddon.MOD_ID + ".star");
    }

    @Override public String getUnlocalizedName(ItemStack stack) {
        return super.getUnlocalizedName() + "." + StarType.fromId(stack.getItemDamage()).key;
    }

    @Override @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister register) {
        StarType[] types = StarType.values();
        icons = new IIcon[types.length];
        for (StarType type : types) icons[type.ordinal()] = register.registerIcon(NTMAddon.MOD_ID + ":" + type.key);
    }

    @Override @SideOnly(Side.CLIENT)
    public IIcon getIconFromDamage(int meta) { return icons[StarType.fromId(meta).ordinal()]; }

    @Override @SideOnly(Side.CLIENT)
    public void getSubItems(Item item, CreativeTabs tab, List list) {
        for (StarType type : StarType.values()) list.add(new ItemStack(item, 1, type.ordinal()));
    }

    @Override @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, EntityPlayer player, List lines, boolean advanced) {
        lines.add(StatCollector.translateToLocalFormatted("item.ntm_addon.star.size", StarType.fromId(stack.getItemDamage()).diameter));
        lines.add(StatCollector.translateToLocal("item.ntm_addon.star.heat"));
        lines.add(StatCollector.translateToLocal("item.ntm_addon.star.place"));
        lines.add(StatCollector.translateToLocal("item.ntm_addon.star.remove"));
    }

    @Override public boolean onItemUse(ItemStack stack, EntityPlayer player, World world, int x, int y, int z,
                                      int face, float hitX, float hitY, float hitZ) {
        if (face < 0 || face >= 6 || !player.canPlayerEdit(x, y, z, face, stack)) return false;
        if (world.isRemote) return true;
        StarType type = StarType.fromId(stack.getItemDamage());
        double d = 0.5 + type.radius();
        EntityStar star = new EntityStar(world, type, x + 0.5 + Facing.offsetsXForSide[face] * d,
                y + 0.5 + Facing.offsetsYForSide[face] * d - type.radius(), z + 0.5 + Facing.offsetsZForSide[face] * d);
        if (!world.spawnEntityInWorld(star)) return false;
        if (!player.capabilities.isCreativeMode) stack.stackSize--;
        return true;
    }

    @Override public boolean onEntityItemUpdate(EntityItem item) {
        if (item.worldObj.isRemote || !item.onGround || item.isDead) return false;
        StarType type = StarType.fromId(item.getEntityItem().getItemDamage());
        if (!item.worldObj.spawnEntityInWorld(new EntityStar(item.worldObj, type, item.posX,
                item.boundingBox.minY, item.posZ))) return false;
        item.setDead();
        return true;
    }
}
