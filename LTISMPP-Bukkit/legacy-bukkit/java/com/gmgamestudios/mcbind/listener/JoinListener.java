package com.gmgamestudios.mcbind.listener;

import com.gmgamestudios.mcbind.GMSSMPPPlugin;
import com.gmgamestudios.mcbind.service.BindingService;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * 进服/下线监听器。
 *
 *  - 玩家加入：即时同步在线状态到网站 + 异步查询绑定状态（封禁则踢出）
 *  - 玩家下线：即时同步在线状态到网站
 *
 * 白名单 / 权限联动属于「进阶」需求，在本插件里预留了 hook 点，可按需扩展。
 */
public final class JoinListener implements Listener {

    private final GMSSMPPPlugin plugin;

    public JoinListener(GMSSMPPPlugin plugin) {
        this.plugin = plugin;
    }

    /** 玩家加入：同步在线状态 + 校验绑定状态（异步，避免阻塞主线程） */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        String name = player.getName();
        String uuid = player.getUniqueId().toString();

        // 事件驱动：玩家加入即上报在线状态
        plugin.syncOnlineStatus("join:" + name);

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            BindingService service = new BindingService(plugin.getApiClient());
            BindingService.StatusResult status = service.status(name, uuid);

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!status.reachable) {
                    plugin.getLogger().warning("Could not reach site API for player " + name + ": " + status.error);
                    return;
                }

                if (!status.bound) {
                    player.sendMessage(ChatColor.GRAY + "Your Minecraft account is not linked to a site account yet.");
                    plugin.getLogger().info(name + " (unbound) joined.");
                    return;
                }

                if ("frozen".equalsIgnoreCase(status.status)) {
                    player.kickPlayer(ChatColor.RED + "Your account has been frozen. Contact support.");
                    plugin.getLogger().info("Kicked frozen player: " + name);
                    return;
                }

                player.sendMessage(ChatColor.GREEN + "Welcome back! Linked as " + status.role + ".");
                plugin.getLogger().info(name + " joined as " + status.role
                        + " (site user: " + status.siteUser + ")");
            });
        });
    }

    /** 玩家下线：同步在线状态（延迟 1 tick，确保在线列表已移除该玩家） */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        String name = player.getName();

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            plugin.syncOnlineStatus("quit:" + name);
        }, 1L);
    }
}