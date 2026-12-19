
package com.example.slabproofing;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

public class SlabPlacer {

    private static final int MAX_PLACEMENTS_PER_BATCH = 128;
    private static final int WAIT_BETWEEN_BATCHES = 10;
    private static final int SCAN_BUDGET_PER_TICK = 8192;

    private static final Map<UUID, PlacementJob> ACTIVE_JOBS =
            new HashMap<>();

    private static boolean tickRegistered = false;

    public static int start(
            CommandSourceStack source,
            int radius
    ) throws CommandSyntaxException {

        ServerPlayer player = source.getPlayerOrException();

        ServerLevel level = (ServerLevel) player.level();

        if (!player.getAbilities().instabuild
                && findSlabSlot(player) == -1
                && !player.getOffhandItem().is(Items.STONE_SLAB)) {

            source.sendFailure(
                    Component.literal(
                            "Je hebt geen Stone Slabs in je inventaris!"
                    )
            );

            return 0;
        }

        if (!tickRegistered) {
            ServerTickEvents.END_SERVER_TICK.register(
                    SlabPlacer::onServerTick
            );

            tickRegistered = true;
        }

        BlockPos center = BlockPos.containing(
                player.getX(),
                player.getY(),
                player.getZ()
        );

        ACTIVE_JOBS.remove(player.getUUID());

        PlacementJob job = new PlacementJob(
                level,
                center,
                radius
        );

        ACTIVE_JOBS.put(player.getUUID(), job);

        source.sendSuccess(
                () -> Component.literal(
                        "Slab Proofing gestart! Radius: " + radius
                ),
                false
        );

        return 1;
    }

    private static void onServerTick(MinecraftServer server) {

        Iterator<Map.Entry<UUID, PlacementJob>> iterator =
                ACTIVE_JOBS.entrySet().iterator();

        while (iterator.hasNext()) {

            Map.Entry<UUID, PlacementJob> entry = iterator.next();
            PlacementJob job = entry.getValue();

            ServerPlayer player = server.getPlayerList()
                    .getPlayer(entry.getKey());

            if (player == null || player.isRemoved()) {
                iterator.remove();
                continue;
            }

            if (player.level() != job.level) {

                player.sendSystemMessage(
                        Component.literal(
                                "Slab Proofing gestopt: je hebt de wereld verlaten."
                        )
                );

                iterator.remove();
                continue;
            }

            if (job.cooldown > 0) {
                job.cooldown--;
                continue;
            }

            int scanned = 0;

            while (scanned < SCAN_BUDGET_PER_TICK
                    && job.placedInBatch < MAX_PLACEMENTS_PER_BATCH
                    && !job.finished
                    && !job.exhausted) {

                BlockPos target = job.nextPosition();

                if (target == null) {
                    break;
                }

                scanned++;

                if (target.distSqr(job.center)
                        > (double) job.radius * job.radius) {
                    continue;
                }

                if (!SlabChecker.isSuitablePosition(
                        job.level,
                        target
                )) {
                    continue;
                }

                int slot = -1;

                if (!player.getAbilities().instabuild) {

                    slot = findSlabSlot(player);

                    if (slot == -1
                            && !player.getOffhandItem().is(Items.STONE_SLAB)) {

                        player.sendSystemMessage(
                                Component.literal(
                                        "Slab Proofing gestopt: je hebt geen Stone Slabs meer."
                                )
                        );

                        job.finished = true;
                        break;
                    }
                }

                BlockState slabState = Blocks.STONE_SLAB
                        .defaultBlockState()
                        .setValue(SlabBlock.TYPE, SlabType.BOTTOM);

                if (job.level.setBlock(target, slabState, 3)) {

                    if (!player.getAbilities().instabuild) {

                        if (slot != -1) {
                            player.getInventory().removeItem(slot, 1);
                        } else {
                            player.getOffhandItem().shrink(1);
                        }
                    }

                    job.placedTotal++;
                    job.placedInBatch++;
                }
            }

            if (job.finished) {
                iterator.remove();
                continue;
            }

            if (job.placedInBatch >= MAX_PLACEMENTS_PER_BATCH) {
                job.placedInBatch = 0;
                job.cooldown = WAIT_BETWEEN_BATCHES;
            }

            if (job.isExhausted()) {

                player.sendSystemMessage(
                        Component.literal(
                                "Slab Proofing voltooid! Totaal geplaatst: "
                                        + job.placedTotal
                                        + " slabs."
                        )
                );

                iterator.remove();
            }
        }
    }

    private static int findSlabSlot(ServerPlayer player) {

        for (int i = 0;
             i < player.getInventory().getContainerSize();
             i++) {

            ItemStack stack = player.getInventory().getItem(i);

            if (stack.is(Items.STONE_SLAB) && !stack.isEmpty()) {
                return i;
            }
        }

        return -1;
    }

    private static class PlacementJob {

        private final ServerLevel level;
        private final BlockPos center;
        private final int radius;

        private int cursorX;
        private int cursorY;
        private int cursorZ;

        private final int maxX;
        private final int maxY;
        private final int maxZ;

        private int placedInBatch = 0;
        private int placedTotal = 0;
        private int cooldown = 0;

        private boolean finished = false;
        private boolean exhausted = false;

        private PlacementJob(
                ServerLevel level,
                BlockPos center,
                int radius
        ) {

            this.level = level;
            this.center = center;
            this.radius = radius;

            this.cursorX = center.getX() - radius;
            this.cursorY = center.getY() - radius;
            this.cursorZ = center.getZ() - radius;

            this.maxX = center.getX() + radius;
            this.maxY = center.getY() + radius;
            this.maxZ = center.getZ() + radius;
        }

        private BlockPos nextPosition() {

            if (finished || exhausted) {
                return null;
            }

            BlockPos result = new BlockPos(
                    cursorX,
                    cursorY,
                    cursorZ
            );

            cursorZ++;

            if (cursorZ > maxZ) {

                cursorZ = center.getZ() - radius;
                cursorY++;

                if (cursorY > maxY) {

                    cursorY = center.getY() - radius;
                    cursorX++;

                    if (cursorX > maxX) {
                        exhausted = true;
                    }
                }
            }

            return result;
        }

        private boolean isExhausted() {
            return exhausted;
        }
    }
}
