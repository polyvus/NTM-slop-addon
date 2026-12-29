package com.example.ntmaddon.command;

import com.example.ntmaddon.integration.SingularityIntegration;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

public final class CommandRemoveBlackHoles extends CommandBase {
    @Override public String getCommandName() { return "removeblackholes"; }
    @Override public String getCommandUsage(ICommandSender sender) { return "/removeblackholes"; }
    @Override public int getRequiredPermissionLevel() { return 2; }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length != 0) throw new WrongUsageException(getCommandUsage(sender));
        int removed = 0;
        for (WorldServer world : DimensionManager.getWorlds()) {
            for (Object object : world.loadedEntityList) {
                if (!SingularityIntegration.blackHole.isInstance(object)) continue;
                Entity hole = (Entity) object;
                if (!hole.isDead) {
                    hole.setDead();
                    removed++;
                }
            }
        }
        sender.addChatMessage(new ChatComponentTranslation("message.ntm_addon.black_holes_removed", removed));
    }
}
