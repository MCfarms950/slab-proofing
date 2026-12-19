
package com.example.slabproofing;

import com.mojang.brigadier.Command;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;

public class ModCommands {

    private static final int DEFAULT_RADIUS = 32;
    private static final int MIN_RADIUS = 4;
    private static final int MAX_RADIUS = 128;

    public static void register() {
        CommandRegistrationCallback.EVENT.register(
            (dispatcher, registryAccess, environment) -> {
                dispatcher.register(
                    Commands.literal("slabproofing")
                        .requires(Commands.hasPermission(2))
                        .executes(context ->
                            SlabPlacer.start(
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
                        ).executes(context ->
                            SlabPlacer.start(
                                context.getSource(),
                                IntegerArgument.getInteger(
                                    context,
                                    "radius"
                                )
                            )
                        ))
                );
            }
        );
    }
}
