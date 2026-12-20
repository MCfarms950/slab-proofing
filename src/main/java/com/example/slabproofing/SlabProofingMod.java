package com.example.slabproofing;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SlabProofingMod implements ModInitializer {

    public static final String MOD_ID = "slabproofing";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ModCommands.register();
        SlabPlacer.init();
        LOGGER.info("Slab Proofing initialized");
    }
}
