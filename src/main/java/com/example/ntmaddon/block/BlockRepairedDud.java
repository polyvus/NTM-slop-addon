package com.example.ntmaddon.block;

import com.example.ntmaddon.integration.DudRepairIntegration;
import com.example.ntmaddon.integration.RepairedDudTileEntity;
import com.example.ntmaddon.registry.BlockRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.ITileEntityProvider;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/** Fixed duds are separate block instances so they cannot inherit normal-dud block state. */
public class BlockRepairedDud extends Block implements ITileEntityProvider {
    private static final String[] TYPES = {"balefire", "conventional", "nuke", "salted"};

    public BlockRepairedDud() {
        super(Material.rock);
        setBlockName("repaired_dud");
        setBlockTextureName("iron_block");
        setHardness(3.0F);
        setResistance(10.0F);
        setHarvestLevel("pickaxe", 2);
    }

    @Override public boolean hasTileEntity(int metadata) { return true; }
    @Override public TileEntity createNewTileEntity(World world, int metadata) { return new RepairedDudTileEntity(); }
    @Override public int damageDropped(int metadata) { return normalize(metadata); }
    @Override public int getRenderType() { return -1; }
    @Override public boolean isOpaqueCube() { return false; }
    @Override public boolean renderAsNormalBlock() { return false; }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int metadata) {
        Block normal = DudRepairIntegration.getDudBlock();
        return normal == null ? super.getIcon(side, metadata) : normal.getIcon(side, normalize(metadata));
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void getSubBlocks(Item item, CreativeTabs tab, List list) {
        for (int i = 0; i < TYPES.length; i++) list.add(new ItemStack(item, 1, i));
    }

    @Override
    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        int facing = placer == null ? 0 : MathHelper.floor_double(placer.rotationYaw * 4.0F / 360.0F + 0.5D) & 3;
        if (world.isRemote) {
            TileEntity tile = world.getTileEntity(x, y, z);
            if (tile instanceof RepairedDudTileEntity) ((RepairedDudTileEntity) tile).placementFacing = facing;
            return;
        }
        DudRepairIntegration.markFixed(world, x, y, z, facing);
    }

    public static int normalize(int metadata) { return metadata >= 0 && metadata < TYPES.length ? metadata : 0; }
}
