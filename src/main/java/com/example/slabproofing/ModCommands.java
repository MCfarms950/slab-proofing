package com.example.slabproofing;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;

public class ModCommands {

    private static final int DEFAULT_RADIUS = 32;
    private static final int MIN_RADIUS = 4;
    private static final int MAX_RADIUS = 128;

    public static void register() {
        CommandRegistrationCallback.EVENT.register(
            (dispatcher, registryAccess, environment) ->
                dispatcher.register(
                    Commands.literal("slabproofing")
                        // /slabproofing
                        .executes(ctx -> SlabPlacer.start(
                            ctx.getSource(), DEFAULT_RADIUS))
                        // /slabproofing cancel
                        .then(Commands.literal("cancel")
                            .executes(ctx -> SlabPlacer.cancel(
                                ctx.getSource())))
                        // /slabproofing <radius>
                        .then(Commands.argument("radius",
                                IntegerArgumentType.integer(
                                    MIN_RADIUS, MAX_RADIUS))
                            .executes(ctx -> SlabPlacer.start(
                                ctx.getSource(),
                                IntegerArgumentType.getInteger(
                                    ctx, "radius"))))
                )
        );
    }
}
