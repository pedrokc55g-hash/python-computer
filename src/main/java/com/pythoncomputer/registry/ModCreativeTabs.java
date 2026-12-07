package com.pythoncomputer.registry;

import com.pythoncomputer.PythonComputerMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    private ModCreativeTabs() {}

    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, PythonComputerMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> PYTHON_COMPUTER_TAB =
            CREATIVE_TABS.register("python_computer_tab", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.pythoncomputer"))
                    .icon(() -> new ItemStack(ModBlocks.COMPUTER.get()))
                    .displayItems((params, output) -> {
                        output.accept(ModBlocks.COMPUTER.get());
                        output.accept(ModBlocks.CREATIVE_ENERGY_BLOCK.get());
                        output.accept(ModBlocks.MONITOR.get());
                        output.accept(ModBlocks.WIRELESS_REDSTONE_RELAY.get());
                        output.accept(ModBlocks.WIRELESS_INVENTORY_RELAY.get());
                        output.accept(ModBlocks.WIRELESS_ENTITY_RELAY.get());
                        output.accept(ModItems.MEMORY_DISK.get());
                        output.accept(ModItems.GUIDE_BOOK.get());
                    })
                    .build());
}
