package com.ltigamestudios.mcbind.listener;

import com.ltigamestudios.mcbind.LTISMPPMod;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * 进服/下线监听。
 *
 *  - 玩家加入：即时同步在线状态到网站 + 异步查询绑定状态（封禁则踢出）
 *  - 玩家下线：延迟到下一 tick 同步在线状态（确保在线列表已移除该玩家）
 *
 * 白名单 / 权限联动属于「进阶」需求，这里预留了 hook 点，可按需扩展。
 */
public final class JoinListener {

    private JoinListener() {
    }

    public static void register(LTISMPPMod mod) {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.player;
            if (player == null) {
                return;
            }
            String name = player.getGameProfile().getName();

            // 事件驱动：玩家加入即上报在线状态
            mod.syncOnlineStatus(server, "join:" + name);

            // 异步查询绑定状态（frozen 则踢出）
            mod.checkPlayerAsync(server, player);
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayNetworkHandler networkHandler = handler;
            if (networkHandler.player == null) {
                return;
            }
            String name = networkHandler.player.getGameProfile().getName();

            // 延迟到下一 tick，确保在线列表已经移除该玩家
            executeLater(server, () -> mod.syncOnlineStatus(server, "quit:" + name));
        });
    }

    private static void executeLater(MinecraftServer server, Runnable task) {
        try {
            server.execute(task);
        } catch (RuntimeException ignored) {
            // 服务器关闭阶段忽略
        }
    }
}
