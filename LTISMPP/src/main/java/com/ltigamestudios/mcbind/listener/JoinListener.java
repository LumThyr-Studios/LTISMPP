package com.ltigamestudios.mcbind.listener;

import com.ltigamestudios.mcbind.LTISMPPMod;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.server.ServerLifecycleHooks;

/**
 * 进服/下线监听（Forge 事件）。
 *
 *  - 玩家加入：即时同步在线状态到网站 + 异步查询绑定状态（封禁则踢出）
 *  - 玩家下线：Forge 在玩家真正移出在线列表之前触发 PlayerLoggedOutEvent，
 *              因此排到下一 tick 开始再同步在线状态
 *
 * 白名单 / 权限联动属于「进阶」需求，这里预留了 hook 点，可按需扩展。
 */
public final class JoinListener {

    private JoinListener() {
    }

    public static void register(LTISMPPMod mod) {
        IEventBus bus = MinecraftForge.EVENT_BUS;

        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> onPlayerJoin(mod, event));
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> onPlayerQuit(mod, event));
    }

    private static void onPlayerJoin(LTISMPPMod mod, PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        String name = player.getGameProfile().getName();

        // 事件驱动：玩家加入即上报在线状态
        mod.syncOnlineStatus(server, "join:" + name);

        // 异步查询绑定状态（frozen 则踢出）
        mod.checkPlayerAsync(server, player);
    }

    private static void onPlayerQuit(LTISMPPMod mod, PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        String name = player.getGameProfile().getName();

        // 此时玩家仍在在线列表中，延迟到下一 tick 开始再上报
        mod.queueQuitSync("quit:" + name);
    }
}
