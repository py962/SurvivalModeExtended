package com.terrainlab.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.terrainlab.TerrainLab;
import com.terrainlab.registry.ModAttachments;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /terrainlab spyglass farview [on|off]: each player's choice of the longer view through a spyglass. */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class SpyglassCommand {

    private SpyglassCommand() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("terrainlab")
                .then(Commands.literal("spyglass")
                        .then(Commands.literal("farview")
                                .executes(SpyglassCommand::show)
                                .then(Commands.literal("on").executes(ctx -> set(ctx, true)))
                                .then(Commands.literal("off").executes(ctx -> set(ctx, false))))));
    }

    private static int show(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        boolean on = player.getData(ModAttachments.SPYGLASS_FAR_VIEW);
        ctx.getSource().sendSuccess(() -> Component.literal(describe(on)), false);
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> ctx, boolean on) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        player.setData(ModAttachments.SPYGLASS_FAR_VIEW, on);
        ctx.getSource().sendSuccess(() -> Component.literal(describe(on)), false);
        return 1;
    }

    private static String describe(boolean on) {
        return on
                ? "Spyglass far view is on: looking through a spyglass raises your render distance to 32 chunks"
                : "Spyglass far view is off";
    }
}
