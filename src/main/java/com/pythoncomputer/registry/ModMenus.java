package com.pythoncomputer.registry;

import com.pythoncomputer.PythonComputerMod;
import com.pythoncomputer.menu.ComputerConfigMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    private ModMenus() {}

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, PythonComputerMod.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<ComputerConfigMenu>> COMPUTER_CONFIG_MENU =
            MENUS.register("computer_config", () -> IMenuTypeExtension.create(ComputerConfigMenu::new));
}
