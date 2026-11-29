package com.dacrazyraccoon.rechiseledorders;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.simibubi.create.api.packager.unpacking.UnpackingHandler;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

@Mod(RechiseledOrders.MOD_ID)
public final class RechiseledOrders {

    public static final String MOD_ID = "rechiseledorders";
    public static final Logger LOGGER = LogUtils.getLogger();
    public static final ResourceLocation MECHANICAL_CHISEL = ResourceLocation.fromNamespaceAndPath("rechiseledcreate", "mechanical_chisel");

    public static final ResourceLocation MECHANICAL_SAW = ResourceLocation.fromNamespaceAndPath("create", "mechanical_saw");

    public RechiseledOrders(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, OrdersConfig.SPEC);
        modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(RechiseledOrders::registerUnpacking));
    }

    private static void registerUnpacking() {
        Block chisel = BuiltInRegistries.BLOCK.get(MECHANICAL_CHISEL);
        if (chisel == Blocks.AIR) {
            LOGGER.error("Mechanical Chisel ({}) not found; chisel orders are disabled", MECHANICAL_CHISEL);
            return;
        }
        UnpackingHandler.REGISTRY.register(chisel, ChiselUnpackingHandler.INSTANCE);
        LOGGER.info("Chisel orders enabled for {}", MECHANICAL_CHISEL);
        registerSaw();
    }

    private static void registerSaw() {
        Block saw = BuiltInRegistries.BLOCK.get(MECHANICAL_SAW);
        if (saw == Blocks.AIR) {
            LOGGER.error("Mechanical Saw ({}) not found; saw orders are disabled", MECHANICAL_SAW);
            return;
        }
        UnpackingHandler.REGISTRY.register(saw, ChiselUnpackingHandler.INSTANCE);
        LOGGER.info("Saw orders enabled for {}", MECHANICAL_SAW);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
