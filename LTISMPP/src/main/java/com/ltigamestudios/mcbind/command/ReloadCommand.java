package com.ltigamestudios.mcbind.command;

import com.ltigamestudios.mcbind.LTISMPPMod;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * /ltimc reload 命令：热重载 config/ltismpp.json。
 */
public final class ReloadCommand {

    private ReloadCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, LTISMPPMod mod) {
        dispatcher.register(Commands.literal("ltimc")
                .requires(source -> source.hasPermission(2))
                .executes(context -> usage(context.getSource()))
                .then(Commands.literal("reload")
                        .executes(context -> {
                            mod.reload();
                            context.getSource().sendSuccess(
                                    () -> Component.literal("LTISMPP configuration reloaded.")
                                            .withStyle(ChatFormatting.GREEN), true);
                            return 1;
                        })));
    }

    private static int usage(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("Usage: /ltimc reload").withStyle(ChatFormatting.YELLOW), false);
        return 1;
    }
}
