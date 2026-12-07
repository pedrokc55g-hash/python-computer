package com.pythoncomputer.registry;

import com.pythoncomputer.PythonComputerMod;
import com.pythoncomputer.fs.DiskData;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModDataComponents {
    private ModDataComponents() {}

    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, PythonComputerMod.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<DiskData>> DISK_DATA =
            DATA_COMPONENTS.registerComponentType("disk_data", builder -> builder
                    .persistent(DiskData.CODEC)
                    .networkSynchronized(DiskData.STREAM_CODEC));
}
