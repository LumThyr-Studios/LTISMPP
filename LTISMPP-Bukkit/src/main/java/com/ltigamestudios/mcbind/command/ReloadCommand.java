package com.ltigamestudios.mcbind.command;

import com.ltigamestudios.mcbind.LTISMPPPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * /ltimc reload 命令：热重载 plugins/LTISMPP/config.yml。
 */
public final class ReloadCommand implements CommandExecutor, TabCompleter {

    private final LTISMPPPlugin plugin;

    public ReloadCommand(LTISMPPPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission(LTISMPPPlugin.ADMIN_PERMISSION)) {
            sender.sendMessage(Component.text("You don't have permission to do this.", NamedTextColor.RED));
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            plugin.reloadPlugin();
            sender.sendMessage(Component.text("LTISMPP configuration reloaded.", NamedTextColor.GREEN));
            return true;
        }
        sender.sendMessage(Component.text("Usage: /ltimc reload", NamedTextColor.YELLOW));
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (sender.hasPermission(LTISMPPPlugin.ADMIN_PERMISSION) && args.length == 1
                && "reload".startsWith(args[0].toLowerCase(Locale.ROOT))) {
            return List.of("reload");
        }
        return Collections.emptyList();
    }
}
