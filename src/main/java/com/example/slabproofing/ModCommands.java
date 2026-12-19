
package com.example.slabproofing;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;

import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.CommandPermissionLevels;

public class ModCommands {

    private static final int DEFAULT_RADIUS = 32;
    private static final int MIN_RADIUS = 4;
    private static final int MAX_RADIUS = 128;

    public static void register() {
        CommandRegistrationCallback.EVENT.register(
                ModCommands::registerCommands
        );
    }

    private static void registerCommands(
            CommandDispatcher<CommandSourceStack> dispatcher,
            CommandBuildContext registryAccess,
            Commands.CommandSelection environment
    ) {
        dispatcher.register(
                Commands.literal("slabproofing")
                        .requires(Commands.hasPermission(
                                CommandPermissionLevels.LEVEL_GAMEMASTERS
                        ))
                        .executes(context ->
                                executeSlabProofing(
                                        context.getSource(),
                                        DEFAULT_RADIUS
                                )
                        )
                        .then(Commands.argument(
                                "radius",
                                IntegerArgument.integer(
                                        MIN_RADIUS,
                                        MAX_RADIUS
                                )
                        ).executes(context -> {
                            int radius = IntegerArgument.getInteger(
                                    context,
                                    "radius"
                            );

                            return executeSlabProofing(
                                    context.getSource(),
                                    radius
                            );
                        }))
        );
    }

    private static int executeSlabProofing(
            CommandSourceStack source,
            int radius
    ) {
        source.sendSuccess(
                () -> Component.literal(
                        "Starting Slab Proofing with radius "
                                + radius + " blocks..."
                ),
                false
        );

        return Command.SINGLE_SUCCESS;
    }
}
