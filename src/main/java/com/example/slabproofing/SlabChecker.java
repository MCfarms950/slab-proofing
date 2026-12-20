package com.example.slabproofing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public class SlabChecker {

    /**
     * true = alleen plekken met blocklight 0 (daar kunnen hostile mobs
     * spawnen). false = alle vrije plekken met stevige ondergrond.
     */
    public static final boolean ONLY_DARK_SPOTS = false;

    /**
     * @param target  positie waar de slab komt (moet leeg zijn)
     * @param scratch hergebruikt object, voorkomt miljoenen allocaties
     */
    public static boolean isSuitablePosition(
            Level level,
            BlockPos target,
            BlockPos.MutableBlockPos scratch
    ) {
        if (!level.isInWorldBounds(target) || !level.hasChunkAt(target)) {
            return false;
        }

        // 1. doelpositie: lucht of vervangbare vegetatie, geen vloeistof
        BlockState targetState = level.getBlockState(target);
        if (!isReplaceable(targetState)
                || !level.getFluidState(target).isEmpty()) {
            return false;
        }

        // 2. ondergrond: bestaat, geen vloeistof, stevig bovenvlak
        scratch.setWithOffset(target, Direction.DOWN);
        if (!level.isInWorldBounds(scratch) || !level.hasChunkAt(scratch)) {
            return false;
        }
        BlockState ground = level.getBlockState(scratch);
        if (ground.isAir() || !level.getFluidState(scratch).isEmpty()) {
            return false;
        }
        if (!ground.isFaceSturdy(level, scratch, Direction.UP)) {
            return false;
        }

        // 3. hoofdruimte: mob is 2 blokken hoog
        scratch.setWithOffset(target, Direction.UP);
        if (!level.isInWorldBounds(scratch) || !level.hasChunkAt(scratch)) {
            return false;
        }
        BlockState above = level.getBlockState(scratch);
        if (!above.getCollisionShape(level, scratch).isEmpty()
                || !level.getFluidState(scratch).isEmpty()) {
            return false;
        }

        // 4. licht
        if (ONLY_DARK_SPOTS
                && level.getBrightness(LightLayer.BLOCK, target) > 0) {
            return false;
        }

        return true;
    }

    /**
     * Lucht of vegetatie die de slab mag vervangen. Pas dit aan als er
     * blokken bij horen of juist niet.
     */
    private static boolean isReplaceable(BlockState state) {
        return state.isAir()
                // alles wat Minecraft zelf als vervangbaar ziet:
                // gras, ferns, dead bush, vines, sneeuwlaagjes, ...
                || state.canBeReplaced()
                || state.is(Blocks.BROWN_MUSHROOM)
                || state.is(Blocks.RED_MUSHROOM)
                || state.is(BlockTags.FLOWERS)
                || state.is(BlockTags.SAPLINGS);
    }
}
