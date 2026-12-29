package com.example.ntmaddon.command;

import java.util.List;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

/** Save the override in the overworld so every dimension of the same save shares it. */
public final class CommandDudFlareFail extends CommandBase {
    private static final String RULE = "ntmAddonDudFlareAlwaysFail";

    private static GameRules rules() {
        return MinecraftServer.getServer().worldServerForDimension(0).getGameRules();
    }

    public static boolean rollMalfunction(World world) {
        return rules().getGameRuleBooleanValue(RULE) || world.rand.nextInt(100) < 35;
    }

    @Override public String getCommandName() { return "dudflarefail"; }
    @Override public String getCommandUsage(ICommandSender sender) { return "/dudflarefail <true|false>"; }
    @Override public int getRequiredPermissionLevel() { return 2; }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length != 1 || !("true".equalsIgnoreCase(args[0]) || "false".equalsIgnoreCase(args[0]))) {
            throw new WrongUsageException(getCommandUsage(sender));
        }
        boolean force = Boolean.parseBoolean(args[0]);
        rules().setOrCreateGameRule(RULE, Boolean.toString(force));
        sender.addChatMessage(new ChatComponentTranslation(force
                ? "message.ntm_addon.dud_fail_always" : "message.ntm_addon.dud_fail_normal"));
    }

    @Override
    public List addTabCompletionOptions(ICommandSender sender, String[] args) {
        return args.length == 1 ? getListOfStringsMatchingLastWord(args, "true", "false") : null;
    }
}
