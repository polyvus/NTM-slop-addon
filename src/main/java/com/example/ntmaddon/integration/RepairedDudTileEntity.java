package com.example.ntmaddon.integration;

import net.minecraft.tileentity.TileEntity;

/** Replaces HBM's radiation-emitting dud tile entity after the dud is repaired. */
public class RepairedDudTileEntity extends TileEntity {
    // Local prediction lives only as long as this tile, even if the server rejects placement.
    public int placementFacing = -1;
    private int age;

    @Override
    public void updateEntity() {
        // Give remote placements time to sync before using the legacy pose for unsaved facings.
        if (worldObj.isRemote && placementFacing < 0 && ++age >= 20) placementFacing = 1;
    }
}
