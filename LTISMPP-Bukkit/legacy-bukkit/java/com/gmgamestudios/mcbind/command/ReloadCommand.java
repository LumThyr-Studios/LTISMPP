package com.gmgamestudios.mcbind.command;

import com.gmgamestudios.mcbind.GMSSMPPPlugin;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

/**
 * /gmmc reload 命令：热重载配置。
 */
public final class ReloadCommand implements CommandExecutor {

    private final GMSSMPPPlugin plugin;

    public ReloadCommand(GMSSMPPPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("gmssmpp.admin")) {
            sender.sendMessage(ChatColor.RED + "You don't have permission to do this.");
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            plugin.reload();
            sender.sendMessage(ChatColor.GREEN + "GMSSMPP configuration reloaded.");
            return true;
        }
        sender.sendMessage(ChatColor.YELLOW + "Usage: /gmmc reload");
        return true;
    }
}