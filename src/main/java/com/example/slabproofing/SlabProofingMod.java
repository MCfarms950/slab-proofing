
package com.example.slabproofing;

import net.fabricmc.api.ModInitializer;

public class SlabProofingMod implements ModInitializer {

    public static final String MOD_ID = "slabproofing";

    @Override
    public void onInitialize() {
        ModCommands.register();

        System.out.println("[Slab Proofing] Mod initialized!");
    }
}
