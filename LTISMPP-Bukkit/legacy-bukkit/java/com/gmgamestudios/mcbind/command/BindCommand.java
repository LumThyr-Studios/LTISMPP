package com.gmgamestudios.mcbind.command;

import com.gmgamestudios.mcbind.GMSSMPPPlugin;
import com.gmgamestudios.mcbind.service.BindingService;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * /bind &lt;code&gt; 命令。
 *
 * 玩家在网站拿到绑定码后，进服执行该命令完成绑定。
 * 绑定码是一次性的，绑定成功后即失效。
 */
public final class BindCommand implements CommandExecutor {

    private final GMSSMPPPlugin plugin;

    public BindCommand(GMSSMPPPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "This command can only be run by a player.");
            return true;
        }
        if (!sender.hasPermission("gmssmpp.bind")) {
            sender.sendMessage(ChatColor.RED + "You don't have permission to do this.");
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(ChatColor.YELLOW + "Usage: /bind <code>");
            sender.sendMessage(ChatColor.GRAY + "Get your code from the website (Account → Minecraft Account).");
            return true;
        }

        Player player = (Player) sender;
        String code = args[0].trim().toUpperCase();
        String name = player.getName();
        String uuid = player.getUniqueId().toString();

        player.sendMessage(ChatColor.GRAY + "Binding your account, please wait...");

        // 异步执行，避免阻塞主线程
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            BindingService service = new BindingService(plugin.getApiClient());
            BindingService.Result result = service.bind(name, uuid, code);

            // 回到主线程发送结果
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (result.success) {
                    player.sendMessage(ChatColor.GREEN + "✓ " + result.message);
                } else {
                    player.sendMessage(ChatColor.RED + "Binding failed: " + result.message);
                }
            });
        });

        return true;
    }
}