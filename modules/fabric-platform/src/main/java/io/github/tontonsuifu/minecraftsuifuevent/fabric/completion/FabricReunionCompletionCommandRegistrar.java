package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import com.mojang.brigadier.Command;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.Objects;

/**
 * {@code /event escape}をFabricコマンドへ登録します。
 */
public final class FabricReunionCompletionCommandRegistrar {
    private FabricReunionCompletionCommandRegistrar() {
    }

    /**
     * 指定したコーディネーターを使うコマンドを登録します。
     *
     * <p>MOD初期化中に一度だけ呼び出してください。</p>
     */
    public static void register(ReunionCompletionCoordinator coordinator) {
        Objects.requireNonNull(coordinator, "coordinator");
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess, environment) ->
                        dispatcher.register(CommandManager.literal("event")
                                .then(CommandManager.literal("escape")
                                        .executes(context -> execute(
                                                context.getSource(),
                                                coordinator
                                        ))))
        );
    }

    private static int execute(
            ServerCommandSource source,
            ReunionCompletionCoordinator coordinator
    ) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal(
                    "このコマンドは脱出するプレイヤー本人が実行してください。"
            ));
            return 0;
        }
        EscapeCommandResult result =
                coordinator.escape(source.getServer(), player);
        if (!result.success()) {
            source.sendError(Text.literal(result.message()));
            return 0;
        }
        source.sendFeedback(() -> Text.literal(result.message()), true);
        return Command.SINGLE_SUCCESS;
    }
}
