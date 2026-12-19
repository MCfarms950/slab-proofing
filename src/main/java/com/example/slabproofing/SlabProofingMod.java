
package com.example.slabproofing;

import net.fabricmc.api.ModInitializer;

public class SlabProofingMod implements ModInitializer {

    @Override
    public void onInitialize() {
        ModCommands.register();

        System.out.println("Slab Proofing mod is geladen!");
    }
}
