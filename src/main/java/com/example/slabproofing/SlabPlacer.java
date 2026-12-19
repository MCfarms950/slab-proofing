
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

    // Instellingen
    private static final int MAX_PLACEMENTS_PER_BATCH = 128;
    private static final int WAIT_BETWEEN_BATCHES = 10;
    private static final int SCAN_BUDGET_PER_TICK = 8192;

    private static final Map<UUID, PlacementJob> ACTIVE_JOBS =
            new HashMap<>();

    private static boolean tickRegistered = false;

    /**
     * Start het automatisch plaatsen van slabs.
     */
    public static int start(
            CommandSourceStack source,
            int radius
    ) throws CommandSyntaxException {

        ServerPlayer player = source.getPlayerOrException();

        ServerLevel level = player.serverLevel();

        // Controleer of de speler slabs heeft.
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

        // Registreer de tick-event slechts één keer.
        if (!tickRegistered) {
            ServerTickEvents.END_SERVER_TICK.register(
                    SlabPlacer::onServerTick
            );

            tickRegistered = true;
        }

        // Startpositie vastleggen.
        BlockPos center = BlockPos.containing(
                player.getX(),
                player.getY(),
                player.getZ()
        );

        // Eventuele vorige opdracht vervangen.
        ACTIVE_JOBS.remove(player.getUUID());

        PlacementJob job = new PlacementJob(
                player,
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

    /**
     * Wordt eenmaal per server tick uitgevoerd.
     */
    private static void onServerTick(MinecraftServer server) {

        Iterator<Map.Entry<UUID, PlacementJob>> iterator =
                ACTIVE_JOBS.entrySet().iterator();

        while (iterator.hasNext()) {

            Map.Entry<UUID, PlacementJob> entry = iterator.next();

            PlacementJob job = entry.getValue();

            ServerPlayer player = server.getPlayerList()
                    .getPlayer(entry.getKey());

            // Stop wanneer de speler offline is.
            if (player == null || player.isRemoved()) {
                iterator.remove();
                continue;
            }

            // Stop wanneer de speler van wereld verandert.
            if (player.serverLevel() != job.level) {

                player.sendSystemMessage(
                        Component.literal(
                                "Slab Proofing gestopt: je hebt de wereld verlaten."
                        )
                );

                iterator.remove();
                continue;
            }

            // Wacht tussen batches.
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

                // Controleer of de positie binnen de bol ligt.
                if (target.distSqr(job.center)
                        > (double) job.radius * job.radius) {
                    continue;
                }

                // Controleer of de positie geschikt is.
                if (!SlabChecker.isSuitablePosition(
                        job.level,
                        target
                )) {
                    continue;
                }

                // Survival: zoek een Stone Slab.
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

                // Maak altijd een onderste Stone Slab.
                BlockState slabState = Blocks.STONE_SLAB
                        .defaultBlockState()
                        .setValue(SlabBlock.TYPE, SlabType.BOTTOM);

                // Plaats de slab.
                if (job.level.setBlock(target, slabState, 3)) {

                    // Verbruik één slab in Survival.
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

            // Alle posities afgewerkt of geen slabs meer.
            if (job.finished) {

                iterator.remove();
                continue;
            }

            // Volgende batch na 10 ticks.
            if (job.placedInBatch >= MAX_PLACEMENTS_PER_BATCH) {

                job.placedInBatch = 0;
                job.cooldown = WAIT_BETWEEN_BATCHES;
            }

            // Laatste positie verwerkt.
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

    /**
     * Zoek een Stone Slab in de gewone inventaris.
     */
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

    /**
     * Bevat alle gegevens van één plaatsingsopdracht.
     */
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
                ServerPlayer player,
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

        /**
         * Geeft de volgende positie binnen het zoekgebied.
         */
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
