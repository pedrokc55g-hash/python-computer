package com.pythoncomputer.registry;

import com.pythoncomputer.PythonComputerMod;
import com.pythoncomputer.block.ComputerBlock;
import com.pythoncomputer.block.CreativeEnergyBlock;
import com.pythoncomputer.block.MonitorBlock;
import com.pythoncomputer.block.WirelessEntityRelayBlock;
import com.pythoncomputer.block.WirelessInventoryRelayBlock;
import com.pythoncomputer.block.WirelessRedstoneRelayBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    private ModBlocks() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(PythonComputerMod.MOD_ID);

    public static final DeferredBlock<ComputerBlock> COMPUTER = BLOCKS.register("computer",
            () -> new ComputerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(3.0F, 6.0F)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .lightLevel(state -> state.getValue(ComputerBlock.STATUS) == ComputerBlock.Status.OFF ? 0 : 7)));

    public static final DeferredBlock<CreativeEnergyBlock> CREATIVE_ENERGY_BLOCK = BLOCKS.register("creative_energy_block",
            () -> new CreativeEnergyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.EMERALD)
                    .strength(3.0F, 12.0F)
                    .sound(SoundType.METAL)
                    .lightLevel(state -> 12)));

    public static final DeferredBlock<MonitorBlock> MONITOR = BLOCKS.register("monitor",
            () -> new MonitorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(2.5F, 5.0F)
                    .sound(SoundType.GLASS)
                    .lightLevel(state -> state.getValue(MonitorBlock.LIT) ? 10 : 0)));

    public static final DeferredBlock<WirelessRedstoneRelayBlock> WIRELESS_REDSTONE_RELAY = BLOCKS.register("wireless_redstone_relay",
            () -> new WirelessRedstoneRelayBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0F, 5.0F)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .lightLevel(state -> state.getValue(WirelessRedstoneRelayBlock.ACTIVE) ? 7 : 0)));

    public static final DeferredBlock<WirelessInventoryRelayBlock> WIRELESS_INVENTORY_RELAY = BLOCKS.register("wireless_relay_inventory",
            () -> new WirelessInventoryRelayBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0F, 5.0F)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .lightLevel(state -> state.getValue(WirelessInventoryRelayBlock.ACTIVE) ? 7 : 0)));

    public static final DeferredBlock<WirelessEntityRelayBlock> WIRELESS_ENTITY_RELAY = BLOCKS.register("wireless_relay_entity",
            () -> new WirelessEntityRelayBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0F, 5.0F)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .lightLevel(state -> state.getValue(WirelessEntityRelayBlock.ACTIVE) ? 7 : 0)));
}
