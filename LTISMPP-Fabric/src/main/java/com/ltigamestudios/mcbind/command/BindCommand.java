package com.ltigamestudios.mcbind.command;

import com.ltigamestudios.mcbind.LTISMPPMod;
import com.ltigamestudios.mcbind.service.BindingService;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.Locale;

/**
 * /bind &lt;code&gt; 命令。
 *
 * 玩家在网站拿到绑定码后，进服执行该命令完成绑定。
 * 绑定码是一次性的，绑定成功后即失效。
 */
public final class BindCommand {

    private BindCommand() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher, LTISMPPMod mod) {
        dispatcher.register(CommandManager.literal("bind")
                .executes(context -> usage(context.getSource()))
                .then(CommandManager.argument("code", StringArgumentType.word())
                        .executes(context -> execute(context, mod))));
    }

    private static int usage(ServerCommandSource source) {
        source.sendFeedback(() -> Text.literal("Usage: /bind <code>").formatted(Formatting.YELLOW), false);
        source.sendFeedback(() -> Text.literal("Get your code from the website (Account -> Minecraft Account).")
                .formatted(Formatting.GRAY), false);
        return 1;
    }

    private static int execute(CommandContext<ServerCommandSource> context, LTISMPPMod mod)
            throws CommandSyntaxException {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayerOrThrow();

        String code = StringArgumentType.getString(context, "code").trim().toUpperCase(Locale.ROOT);
        String name = player.getGameProfile().getName();
        String uuid = player.getUuid().toString();

        player.sendMessage(Text.literal("Binding your account, please wait...").formatted(Formatting.GRAY));

        // 异步执行，避免阻塞主线程；结果回到主线程发送
        mod.bindAsync(source.getServer(), name, uuid, code, result -> {
            if (result.success) {
                player.sendMessage(Text.literal("[LTI] " + result.message).formatted(Formatting.GREEN));
            } else {
                player.sendMessage(Text.literal("Binding failed: " + result.message).formatted(Formatting.RED));
            }
        });

        return 1;
    }
}
