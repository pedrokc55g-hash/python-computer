package com.pythoncomputer.client;

import com.pythoncomputer.PythonComputerMod;
import com.pythoncomputer.client.gui.ComputerConfigScreen;
import com.pythoncomputer.client.render.MonitorBlockEntityRenderer;
import com.pythoncomputer.registry.ModBlockEntities;
import com.pythoncomputer.registry.ModMenus;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = PythonComputerMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientEvents {
    private ClientEvents() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.MONITOR_BE.get(), MonitorBlockEntityRenderer::new);
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.COMPUTER_CONFIG_MENU.get(), ComputerConfigScreen::new);
    }
}
