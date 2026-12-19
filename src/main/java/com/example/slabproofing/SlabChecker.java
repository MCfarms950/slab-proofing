
package com.example.slabproofing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;

public class SlabChecker {

    public static boolean isSuitablePosition(
            Level level,
            BlockPos target
    ) {
        BlockPos ground = target.below();

        // Controleer wereldgrenzen
        if (!level.isInWorldBounds(target)
                || !level.isInWorldBounds(ground)) {
            return false;
        }

        // Controleer of beide chunks geladen zijn
        if (!level.hasChunkAt(target)
                || !level.hasChunkAt(ground)) {
            return false;
        }

        BlockState targetState = level.getBlockState(target);
        BlockState groundState = level.getBlockState(ground);

        // Doelpositie moet volledig leeg zijn
        if (!targetState.isAir()) {
            return false;
        }

        // Geen vloeistoffen
        if (!level.getFluidState(target).isEmpty()
                || !level.getFluidState(ground).isEmpty()) {
            return false;
        }

        // Ondergrond moet bestaan
        if (groundState.isAir()) {
            return false;
        }

        // Bestaande slabs ongemoeid laten
        if (groundState.getBlock() instanceof SlabBlock) {
            return false;
        }

        // Ondergrond moet een stevig bovenvlak hebben
        return groundState.isFaceSturdy(
                level,
                ground,
                Direction.UP
        );
    }

}
