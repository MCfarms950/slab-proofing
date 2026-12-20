package com.example.slabproofing;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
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
    private static final int WAIT_BETWEEN_BATCHES = 10; // ticks
    private static final int SCAN_BUDGET_PER_TICK = 16384; // posities

    private static final Map<UUID, PlacementJob> ACTIVE_JOBS = new HashMap<>();

    /** Eenmalig aanroepen vanuit onInitialize. */
    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(SlabPlacer::onServerTick);

        // speler verlaat de wereld -> proces direct stoppen
        ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) ->
                        ACTIVE_JOBS.remove(handler.getPlayer().getUUID()));

        // server stopt (ook singleplayer) -> geen oude jobs bewaren
        ServerLifecycleEvents.SERVER_STOPPED.register(
                server -> ACTIVE_JOBS.clear());
    }

    // ------------------------------------------------------------------
    // Commando's
    // ------------------------------------------------------------------

    public static int start(CommandSourceStack source, int radius)
            throws CommandSyntaxException {

        ServerPlayer player = source.getPlayerOrException();

        if (ACTIVE_JOBS.containsKey(player.getUUID())) {
            source.sendFailure(Component.literal(
                    "Slab Proofing is already running. "
                            + "Use /slabproofing cancel to stop it."));
            return 0;
        }

        if (!player.isCreative() && findSlabSlot(player) == -1) {
            source.sendFailure(Component.literal(
                    "You need at least one slab in your inventory."));
            return 0;
        }

        BlockPos center = BlockPos.containing(
                player.getX(), player.getY(), player.getZ());

        ACTIVE_JOBS.put(player.getUUID(),
                new PlacementJob((ServerLevel) player.level(), center, radius));

        source.sendSuccess(() -> Component.literal(
                "Slab Proofing started. Radius: " + radius), false);
        return 1;
    }

    public static int cancel(CommandSourceStack source)
            throws CommandSyntaxException {

        ServerPlayer player = source.getPlayerOrException();

        if (ACTIVE_JOBS.remove(player.getUUID()) == null) {
            source.sendFailure(Component.literal(
                    "No Slab Proofing process is running."));
            return 0;
        }

        source.sendSuccess(() -> Component.literal(
                "Slab Proofing cancelled."), false);
        return 1;
    }

    // ------------------------------------------------------------------
    // Tick-logica
    // ------------------------------------------------------------------

    private static void onServerTick(MinecraftServer server) {
        Iterator<Map.Entry<UUID, PlacementJob>> it =
                ACTIVE_JOBS.entrySet().iterator();

        while (it.hasNext()) {
            Map.Entry<UUID, PlacementJob> entry = it.next();
            PlacementJob job = entry.getValue();

            ServerPlayer player =
                    server.getPlayerList().getPlayer(entry.getKey());

            if (player == null || player.isRemoved()) {
                it.remove();
                continue;
            }

            if (player.level() != job.level) {
                player.sendSystemMessage(Component.literal(
                        "Slab Proofing stopped: you left the dimension."));
                it.remove();
                continue;
            }

            if (job.cooldown > 0) {
                job.cooldown--;
                continue;
            }

            boolean done = job.scanning
                    ? tickScan(job, player)
                    : tickPlace(job, player);

            if (done) {
                it.remove();
            }
        }
    }

    /** Fase 1: bol scannen en geschikte posities verzamelen. */
    private static boolean tickScan(PlacementJob job, ServerPlayer player) {
        long r2 = (long) job.radius * job.radius;
        int cx = job.center.getX();
        int cy = job.center.getY();
        int cz = job.center.getZ();

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int i = 0; i < SCAN_BUDGET_PER_TICK && job.x <= job.maxX; i++) {
            long dx = job.x - cx;
            long dy = job.y - cy;
            long dz = job.z - cz;

            if (dx * dx + dy * dy + dz * dz <= r2) {
                pos.set(job.x, job.y, job.z);
                if (SlabChecker.isSuitablePosition(
                        job.level, pos, job.scratch)) {
                    job.targets.add(pos.asLong());
                }
            }

            // cursor verder
            if (++job.z > job.maxZ) {
                job.z = cz - job.radius;
                if (++job.y > job.maxY) {
                    job.y = cy - job.radius;
                    job.x++;
                }
            }
        }

        if (job.x <= job.maxX) {
            return false; // scan loopt door in volgende tick
        }

        if (job.targets.isEmpty()) {
            player.sendSystemMessage(Component.literal(
                    "Spawnproofing finished"));
            return true;
        }

        job.scanning = false;
        return false;
    }

    /** Fase 2: batches van maximaal 128 slabs plaatsen. */
    private static boolean tickPlace(PlacementJob job, ServerPlayer player) {
        boolean creative = player.isCreative();
        int placedThisBatch = 0;

        while (placedThisBatch < MAX_PLACEMENTS_PER_BATCH
                && job.index < job.targets.size()) {

            BlockPos pos = BlockPos.of(job.targets.getLong(job.index));

            // wereld kan sinds de scan veranderd zijn
            if (!SlabChecker.isSuitablePosition(job.level, pos, job.scratch)) {
                job.index++;
                continue;
            }

            BlockState state;
            ItemStack stack = null;

            if (creative) {
                state = Blocks.STONE_SLAB.defaultBlockState();
            } else {
                int slot = findSlabSlot(player);
                if (slot == -1) {
                    int missing = job.targets.size() - job.index;
                    player.sendSystemMessage(Component.literal(
                            "Missing: " + missing + " slabs"));
                    player.sendSystemMessage(Component.literal(
                            "Slab Proofing stopped: out of slabs. Placed: "
                                    + job.placedTotal));
                    return true;
                }
                stack = player.getInventory().getItem(slot);
                Block block = ((BlockItem) stack.getItem()).getBlock();
                state = block.defaultBlockState();
            }

            state = state.setValue(SlabBlock.TYPE, SlabType.BOTTOM);

            if (job.level.setBlock(pos, state, Block.UPDATE_ALL)) {
                if (stack != null) {
                    stack.shrink(1);
                }
                job.placedTotal++;
                placedThisBatch++;
            }
            job.index++;
        }

        if (job.index >= job.targets.size()) {
            player.sendSystemMessage(Component.literal(
                    "Placed: " + job.placedTotal + " Missing: 0"));
            player.sendSystemMessage(Component.literal(
                    "Spawnproofing finished"));
            return true;
        }

        // batch vol -> voortgang melden en 10 ticks wachten
        int remaining = job.targets.size() - job.index;
        int missing = creative
                ? 0
                : Math.max(0, remaining - countSlabs(player));

        player.sendSystemMessage(Component.literal(
                "Placed: " + job.placedTotal + " Missing: " + missing));

        job.cooldown = WAIT_BETWEEN_BATCHES;
        return false;
    }

    // ------------------------------------------------------------------
    // Inventaris
    // ------------------------------------------------------------------

    private static boolean isSlab(ItemStack stack) {
        return !stack.isEmpty()
                && stack.getItem() instanceof BlockItem bi
                && bi.getBlock() instanceof SlabBlock;
    }

    /** Eerst Stone Slabs, anders een willekeurige slab. */
    private static int findSlabSlot(ServerPlayer player) {
        int size = player.getInventory().getContainerSize();

        for (int i = 0; i < size; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (!s.isEmpty() && s.is(Items.STONE_SLAB)) {
                return i;
            }
        }
        for (int i = 0; i < size; i++) {
            if (isSlab(player.getInventory().getItem(i))) {
                return i;
            }
        }
        return -1;
    }

    private static int countSlabs(ServerPlayer player) {
        int total = 0;
        int size = player.getInventory().getContainerSize();
        for (int i = 0; i < size; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (isSlab(s)) {
                total += s.getCount();
            }
        }
        return total;
    }

    // ------------------------------------------------------------------
    // Job
    // ------------------------------------------------------------------

    private static class PlacementJob {
        final ServerLevel level;
        final BlockPos center;
        final int radius;
        final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();

        // scanfase
        boolean scanning = true;
        int x, y, z;
        final int maxX, maxY, maxZ;
        final LongArrayList targets = new LongArrayList();

        // plaatsfase
        int index = 0;
        int placedTotal = 0;
        int cooldown = 0;

        PlacementJob(ServerLevel level, BlockPos center, int radius) {
            this.level = level;
            this.center = center;
            this.radius = radius;

            this.x = center.getX() - radius;
            this.y = center.getY() - radius;
            this.z = center.getZ() - radius;

            this.maxX = center.getX() + radius;
            this.maxY = center.getY() + radius;
            this.maxZ = center.getZ() + radius;
        }
    }
}
