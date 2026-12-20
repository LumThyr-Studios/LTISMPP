package com.ltigamestudios.mcbind.listener;

import com.ltigamestudios.mcbind.LTISMPPPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * 进服/下线监听器。
 *
 * <ul>
 *   <li>玩家加入：即时同步在线状态到网站 + 异步查询绑定状态（frozen 则踢出）</li>
 *   <li>玩家下线：延迟到下一 tick 同步在线状态（确保在线列表已移除该玩家）</li>
 * </ul>
 *
 * <p>白名单 / 权限联动属于「进阶」需求，在本插件里预留了 hook 点，可按需扩展。</p>
 */
public final class JoinListener implements Listener {

    private final LTISMPPPlugin plugin;

    public JoinListener(LTISMPPPlugin plugin) {
        this.plugin = plugin;
    }

    /** 玩家加入：同步在线状态 + 校验绑定状态（异步，避免阻塞主线程）。 */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        // 事件驱动：玩家加入即上报在线状态
        plugin.syncOnlineStatus("join:" + player.getName());

        // 异步查询绑定状态；frozen 玩家会在回调里被踢出
        plugin.checkPlayerAsync(player);
    }

    /** 玩家下线：下一 tick 再收集在线名单，确保该玩家已从在线列表移除。 */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        String name = event.getPlayer().getName();
        plugin.runNextTick(() -> plugin.syncOnlineStatus("quit:" + name));
    }
}
