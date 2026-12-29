package com.example.ntmaddon.client;

import com.example.ntmaddon.integration.DudRepairState;
import com.example.ntmaddon.integration.RepairedDudTileEntity;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Random;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** Draws the HBM dud model with the supplied repaired UV texture. */
public class RenderRepairedDud extends TileEntitySpecialRenderer {
    private static final String[] MODEL_NAMES = {"dud_balefire", "dud_conventional", "dud_nuke", "dud_salted"};
    private static final ResourceLocation[] TEXTURES = {
            new ResourceLocation("ntm_addon", "textures/models/bombs/dud_balefire_rep.png"),
            new ResourceLocation("ntm_addon", "textures/models/bombs/dud_conventional_rep.png"),
            new ResourceLocation("ntm_addon", "textures/models/bombs/dud_nuke_rep.png"),
            new ResourceLocation("ntm_addon", "textures/models/bombs/dud_salted_rep.png")
    };

    @Override
    public void renderTileEntityAt(TileEntity tile, double x, double y, double z, float partialTick) {
        int type = tile.getBlockMetadata();
        if (type < 0 || type >= MODEL_NAMES.length) type = 0;
        Object model = getModel(MODEL_NAMES[type]);
        if (model == null) return;

        boolean repaired = tile instanceof RepairedDudTileEntity || (tile.getWorldObj() != null
                && DudRepairState.isRepaired(tile.getWorldObj(), tile.xCoord, tile.yCoord, tile.zCoord));
        int placedFacing = repaired
                ? DudRepairState.getFacing(tile.getWorldObj(), tile.xCoord, tile.yCoord, tile.zCoord) : -1;
        boolean fixedPlacementPose = repaired;
        if (placedFacing < 0 && tile instanceof RepairedDudTileEntity) {
            placedFacing = ((RepairedDudTileEntity) tile).placementFacing;
            if (placedFacing < 0) return;
        }
        if (fixedPlacementPose && placedFacing < 0) placedFacing = 1;
        int liftPixels = type == 0 ? 3 : type == 2 ? 2 : type == 3 ? 5 : 0;

        GL11.glPushMatrix();
        GL11.glTranslated(x + 0.5D, y + (fixedPlacementPose ? 0.5D + liftPixels / 16.0D : 0.0D), z + 0.5D);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_CULL_FACE);
        Random rand = getHbmRandom(tile);
        if (fixedPlacementPose) {
            // Little Boy turns 0/270/180/90 degrees. Its nose is +X, the dud's is +Z.
            GL11.glRotated(90.0D - 90.0D * placedFacing, 0, 1, 0);
        } else {
            GL11.glRotated(rand.nextDouble() * 360.0D, 0, 1, 0);
            GL11.glRotated(rand.nextDouble() * 45.0D + 45.0D, 1, 0, 0);
            GL11.glRotated(rand.nextDouble() * 360.0D, 0, 0, 1);
            GL11.glTranslated(0, 0, -(rand.nextDouble() * 2.0D - 1.0D));
        }
        if (type == 2) GL11.glTranslated(0, 0, 1.25D);
        if (type == 3) GL11.glTranslated(0, 0, 0.5D);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        bindTexture(repaired ? TEXTURES[type] : getOriginalTexture(MODEL_NAMES[type] + "_tex"));
        renderModel(model);
        GL11.glShadeModel(GL11.GL_FLAT);
        GL11.glPopMatrix();
    }

    private static Random getHbmRandom(TileEntity tile) {
        Random random = new Random();
        try {
            Class<?> blockPos = Class.forName("com.hbm.util.fauxpointtwelve.BlockPos");
            Method identity = blockPos.getMethod("getIdentity", int.class, int.class, int.class);
            random.setSeed(((Number) identity.invoke(null, tile.xCoord, tile.yCoord, tile.zCoord)).longValue());
        } catch (Exception ignored) {
            long seed = tile.xCoord * 3129871L ^ tile.zCoord * 116129781L ^ tile.yCoord;
            random.setSeed(seed * seed * 42317861L + seed * 11L);
        }
        return random;
    }

    private static ResourceLocation getOriginalTexture(String name) {
        try {
            Class<?> manager = Class.forName("com.hbm.main.ResourceManager");
            Field field = manager.getField(name);
            return (ResourceLocation) field.get(null);
        } catch (Exception ignored) {
            return new ResourceLocation("hbm", "textures/models/bombs/" + name.replace("_tex", "") + ".png");
        }
    }

    private static Object getModel(String name) {
        try {
            Class<?> manager = Class.forName("com.hbm.main.ResourceManager");
            Field field = manager.getField(name);
            return field.get(null);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void renderModel(Object model) {
        try {
            Method renderAll = model.getClass().getMethod("renderAll");
            renderAll.invoke(model);
        } catch (Exception ignored) {
            // HBM's model API differs between builds; an absent method leaves the block invisible.
        }
    }
}
