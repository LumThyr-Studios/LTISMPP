package com.ltigamestudios.mcbind.command;

import com.ltigamestudios.mcbind.LTISMPPMod;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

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

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, LTISMPPMod mod) {
        dispatcher.register(Commands.literal("bind")
                .executes(context -> usage(context.getSource()))
                .then(Commands.argument("code", StringArgumentType.word())
                        .executes(context -> execute(context, mod))));
    }

    private static int usage(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("Usage: /bind <code>").withStyle(ChatFormatting.YELLOW), false);
        source.sendSuccess(() -> Component.literal("Get your code from the website (Account -> Minecraft Account).")
                .withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int execute(CommandContext<CommandSourceStack> context, LTISMPPMod mod)
            throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();

        String code = StringArgumentType.getString(context, "code").trim().toUpperCase(Locale.ROOT);
        String name = player.getGameProfile().getName();
        String uuid = player.getUUID().toString();

        player.sendSystemMessage(Component.literal("Binding your account, please wait...")
                .withStyle(ChatFormatting.GRAY));

        // 异步执行，避免阻塞主线程；结果回到主线程发送
        mod.bindAsync(source.getServer(), name, uuid, code, result -> {
            if (result.success) {
                player.sendSystemMessage(Component.literal("[LTI] " + result.message)
                        .withStyle(ChatFormatting.GREEN));
            } else {
                player.sendSystemMessage(Component.literal("Binding failed: " + result.message)
                        .withStyle(ChatFormatting.RED));
            }
        });

        return 1;
    }
}
