package com.ltigamestudios.mcbind.command;

import com.ltigamestudios.mcbind.LTISMPPPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * /bind &lt;code&gt; 命令。
 *
 * <p>玩家在网站拿到绑定码后，进服执行该命令完成绑定。
 * 绑定码是一次性的，绑定成功后即失效。</p>
 */
public final class BindCommand implements CommandExecutor {

    private final LTISMPPPlugin plugin;

    public BindCommand(LTISMPPPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("This command can only be run by a player.", NamedTextColor.RED));
            return true;
        }
        if (!sender.hasPermission(LTISMPPPlugin.BIND_PERMISSION)) {
            sender.sendMessage(Component.text("You don't have permission to do this.", NamedTextColor.RED));
            return true;
        }
        if (args.length < 1 || args[0].isBlank()) {
            sender.sendMessage(Component.text("Usage: /bind <code>", NamedTextColor.YELLOW));
            sender.sendMessage(Component.text(
                    "Get your code from the website (Account -> Minecraft Account).", NamedTextColor.GRAY));
            return true;
        }

        String code = args[0].trim().toUpperCase(Locale.ROOT);
        String name = player.getName();
        String uuid = player.getUniqueId().toString();

        player.sendMessage(Component.text("Binding your account, please wait...", NamedTextColor.GRAY));

        // 异步执行，避免阻塞主线程；结果回到主线程后发送
        plugin.bindAsync(name, uuid, code, result -> {
            if (!player.isOnline()) {
                return;
            }
            if (result.success) {
                player.sendMessage(Component.text("[LTI] " + result.message, NamedTextColor.GREEN));
            } else {
                player.sendMessage(Component.text("Binding failed: " + result.message, NamedTextColor.RED));
            }
        });

        return true;
    }
}
