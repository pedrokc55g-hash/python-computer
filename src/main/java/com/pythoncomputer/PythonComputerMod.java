package com.pythoncomputer;

import com.pythoncomputer.network.ModNetworking;
import com.pythoncomputer.registry.ModBlockEntities;
import com.pythoncomputer.registry.ModBlocks;
import com.pythoncomputer.registry.ModCreativeTabs;
import com.pythoncomputer.registry.ModDataComponents;
import com.pythoncomputer.registry.ModItems;
import com.pythoncomputer.registry.ModMenus;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

@Mod(PythonComputerMod.MOD_ID)
public class PythonComputerMod {
    public static final String MOD_ID = "pythoncomputer";

    public PythonComputerMod(IEventBus modEventBus) {
        ModDataComponents.DATA_COMPONENTS.register(modEventBus);
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModCreativeTabs.CREATIVE_TABS.register(modEventBus);

        modEventBus.addListener(ModNetworking::register);
        modEventBus.addListener(this::registerCapabilities);
    }

    private void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.COMPUTER_BE.get(),
                (be, side) -> be.getEnergyStorage()
        );
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.CREATIVE_ENERGY_BE.get(),
                (be, side) -> be.getEnergyStorage()
        );
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.MONITOR_BE.get(),
                (be, side) -> be.getEnergyStorage()
        );
    }
}
