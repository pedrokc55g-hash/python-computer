package com.pythoncomputer.registry;

import com.pythoncomputer.PythonComputerMod;
import com.pythoncomputer.item.GuideBookItem;
import com.pythoncomputer.item.MemoryDiskItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    private ModItems() {}

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PythonComputerMod.MOD_ID);

    public static final DeferredItem<BlockItem> COMPUTER_ITEM = ITEMS.registerSimpleBlockItem(ModBlocks.COMPUTER);
    public static final DeferredItem<BlockItem> CREATIVE_ENERGY_BLOCK_ITEM = ITEMS.registerSimpleBlockItem(ModBlocks.CREATIVE_ENERGY_BLOCK);
    public static final DeferredItem<BlockItem> MONITOR_ITEM = ITEMS.registerSimpleBlockItem(ModBlocks.MONITOR);
    public static final DeferredItem<BlockItem> WIRELESS_RELAY_ITEM = ITEMS.registerSimpleBlockItem(ModBlocks.WIRELESS_REDSTONE_RELAY);
    public static final DeferredItem<BlockItem> WIRELESS_INVENTORY_RELAY_ITEM = ITEMS.registerSimpleBlockItem(ModBlocks.WIRELESS_INVENTORY_RELAY);
    public static final DeferredItem<BlockItem> WIRELESS_ENTITY_RELAY_ITEM = ITEMS.registerSimpleBlockItem(ModBlocks.WIRELESS_ENTITY_RELAY);

    public static final DeferredItem<MemoryDiskItem> MEMORY_DISK = ITEMS.register("memory_disk",
            () -> new MemoryDiskItem(new Item.Properties()));

    public static final DeferredItem<GuideBookItem> GUIDE_BOOK = ITEMS.register("guide_book",
            () -> new GuideBookItem(new Item.Properties()));
}
