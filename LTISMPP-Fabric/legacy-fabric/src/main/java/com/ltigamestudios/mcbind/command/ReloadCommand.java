package com.ltigamestudios.mcbind.command;

import com.ltigamestudios.mcbind.LTISMPPMod;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * /ltimc reload 命令：热重载 config/ltismpp.json。
 */
public final class ReloadCommand {

    private ReloadCommand() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher, LTISMPPMod mod) {
        dispatcher.register(CommandManager.literal("ltimc")
                .requires(source -> source.hasPermissionLevel(2))
                .executes(context -> usage(context.getSource()))
                .then(CommandManager.literal("reload")
                        .executes(context -> {
                            mod.reload();
                            context.getSource().sendFeedback(
                                    () -> Text.literal("LTISMPP configuration reloaded.").formatted(Formatting.GREEN), true);
                            return 1;
                        })));
    }

    private static int usage(ServerCommandSource source) {
        source.sendFeedback(() -> Text.literal("Usage: /ltimc reload").formatted(Formatting.YELLOW), false);
        return 1;
    }
}
