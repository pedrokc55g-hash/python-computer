package com.pythoncomputer.registry;

import com.pythoncomputer.PythonComputerMod;
import com.pythoncomputer.blockentity.ComputerBlockEntity;
import com.pythoncomputer.blockentity.CreativeEnergyBlockEntity;
import com.pythoncomputer.blockentity.MonitorBlockEntity;
import com.pythoncomputer.blockentity.WirelessEntityRelayBlockEntity;
import com.pythoncomputer.blockentity.WirelessInventoryRelayBlockEntity;
import com.pythoncomputer.blockentity.WirelessRedstoneRelayBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    private ModBlockEntities() {}

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, PythonComputerMod.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ComputerBlockEntity>> COMPUTER_BE =
            BLOCK_ENTITIES.register("computer",
                    () -> BlockEntityType.Builder.of(ComputerBlockEntity::new, ModBlocks.COMPUTER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CreativeEnergyBlockEntity>> CREATIVE_ENERGY_BE =
            BLOCK_ENTITIES.register("creative_energy_block",
                    () -> BlockEntityType.Builder.of(CreativeEnergyBlockEntity::new, ModBlocks.CREATIVE_ENERGY_BLOCK.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MonitorBlockEntity>> MONITOR_BE =
            BLOCK_ENTITIES.register("monitor",
                    () -> BlockEntityType.Builder.of(MonitorBlockEntity::new, ModBlocks.MONITOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WirelessRedstoneRelayBlockEntity>> WIRELESS_RELAY_BE =
            BLOCK_ENTITIES.register("wireless_redstone_relay",
                    () -> BlockEntityType.Builder.of(WirelessRedstoneRelayBlockEntity::new, ModBlocks.WIRELESS_REDSTONE_RELAY.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WirelessInventoryRelayBlockEntity>> WIRELESS_INVENTORY_RELAY_BE =
            BLOCK_ENTITIES.register("wireless_relay_inventory",
                    () -> BlockEntityType.Builder.of(WirelessInventoryRelayBlockEntity::new, ModBlocks.WIRELESS_INVENTORY_RELAY.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WirelessEntityRelayBlockEntity>> WIRELESS_ENTITY_RELAY_BE =
            BLOCK_ENTITIES.register("wireless_relay_entity",
                    () -> BlockEntityType.Builder.of(WirelessEntityRelayBlockEntity::new, ModBlocks.WIRELESS_ENTITY_RELAY.get()).build(null));
}
