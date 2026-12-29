package com.example.ntmaddon.client;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraftforge.client.model.IModelCustom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.IItemRenderer;
import org.lwjgl.opengl.GL11;

/** Inventory item renderer matching HBM's RenderCrashedBomb item pose with repaired skins. */
@SideOnly(Side.CLIENT)
public class RenderFixedDudItem implements IItemRenderer {
    private static final String[] MODEL_NAMES = {
            "dud_balefire", "dud_conventional", "dud_nuke", "dud_salted"
    };
    private static final ResourceLocation[] TEXTURES = {
            new ResourceLocation("ntm_addon", "textures/models/bombs/dud_balefire_rep.png"),
            new ResourceLocation("ntm_addon", "textures/models/bombs/dud_conventional_rep.png"),
            new ResourceLocation("ntm_addon", "textures/models/bombs/dud_nuke_rep.png"),
            new ResourceLocation("ntm_addon", "textures/models/bombs/dud_salted_rep.png")
    };

    @Override public boolean handleRenderType(ItemStack stack, ItemRenderType type) {
        return stack != null && (type == ItemRenderType.INVENTORY || type == ItemRenderType.EQUIPPED
                || type == ItemRenderType.EQUIPPED_FIRST_PERSON || type == ItemRenderType.ENTITY);
    }

    @Override public boolean shouldUseRenderHelper(ItemRenderType type, ItemStack stack, ItemRendererHelper helper) {
        return type == ItemRenderType.ENTITY && (helper == ItemRendererHelper.ENTITY_BOBBING
                || helper == ItemRendererHelper.ENTITY_ROTATION);
    }

    @Override public void renderItem(ItemRenderType type, ItemStack stack, Object... data) {
        int metadata = stack.getItemDamage() & 3;
        GL11.glPushMatrix();
        // HBM ItemRenderBase applies this GUI transform before RenderCrashedBomb.renderInventory.
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        if (type == ItemRenderType.INVENTORY) {
            RenderHelper.enableGUIStandardItemLighting();
            GL11.glTranslated(8, 10, 0);
            GL11.glRotated(-30, 1, 0, 0);
            GL11.glRotated(45, 0, 1, 0);
            GL11.glScaled(-1, -1, -1);
            GL11.glTranslated(0.0D, 3.0D, 0.0D);
            GL11.glScaled(2.125D, 2.125D, 2.125D);
            GL11.glRotated(90.0D, 0.0D, 0.0D, 1.0D);
        } else if (type == ItemRenderType.ENTITY) {
            GL11.glScaled(0.375D, 0.375D, 0.375D);
            GL11.glRotated(90, 0, 1, 0);
        } else {
            // HBM ItemRenderBase hand transforms, before the common dud rotation.
            GL11.glTranslated(0.5D, 0.25D, 0);
            GL11.glScaled(0.25D, 0.25D, 0.25D);
            if (type == ItemRenderType.EQUIPPED_FIRST_PERSON) GL11.glRotated(90, 0, 1, 0);
        }
        GL11.glRotated(90.0D, 0.0D, 1.0D, 0.0D);
        drawModel(metadata);
        GL11.glPopMatrix();
    }

    static void drawModel(int metadata) {
        IModelCustom model;
        try {
            model = (IModelCustom) Class.forName("com.hbm.main.ResourceManager").getField(MODEL_NAMES[metadata]).get(null);
        } catch (ReflectiveOperationException absent) {
            return;
        }
        if (model == null) return;
        if (metadata == 1) GL11.glTranslated(0.0D, 0.0D, -0.5D);
        else if (metadata == 2) GL11.glTranslated(0.0D, 0.0D, 1.25D);
        else if (metadata == 3) GL11.glTranslated(0.0D, 0.0D, 0.5D);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        Minecraft.getMinecraft().getTextureManager().bindTexture(TEXTURES[metadata]);
        model.renderAll();
        GL11.glShadeModel(GL11.GL_FLAT);
    }
}
