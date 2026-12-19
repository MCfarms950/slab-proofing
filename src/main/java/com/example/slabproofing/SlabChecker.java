
package com.example.slabproofing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import java.util.ArrayList;
import java.util.List;

public class SlabChecker {

    public static List<BlockPos> findPositions(
            Level level,
            BlockPos center,
            int radius
    ) {
        List<BlockPos> positions = new ArrayList<>();

        int radiusSquared = radius * radius;

        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {

                    if (x*x + y*y + z*z > radiusSquared) {
                        continue;
                    }

                    BlockPos target = center.offset(x, y, z);
                    BlockPos ground = target.below();

                    BlockState targetState =
                            level.getBlockState(target);

                    BlockState groundState =
                            level.getBlockState(ground);

                    FluidState targetFluid =
                            level.getFluidState(target);

                    FluidState groundFluid =
                            level.getFluidState(ground);

                    if (!targetState.isAir()) continue;
                    if (!targetFluid.isEmpty()) continue;
                    if (groundState.isAir()) continue;
                    if (!groundFluid.isEmpty()) continue;
                    if (groundState.getBlock() == Blocks.WATER) continue;

                    if (groundState.getBlock() instanceof SlabBlock) {
                        continue;
                    }

                    if (!groundState.isFaceSturdy(
                            level,
                            ground,
                            Direction.UP
                    )) {
                        continue;
                    }

                    positions.add(target.immutable());
                }
            }
        }

        return positions;
    }
}
