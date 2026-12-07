package com.pythoncomputer.item;

import com.pythoncomputer.fs.DiskData;
import com.pythoncomputer.registry.ModDataComponents;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

public class MemoryDiskItem extends Item {
    public MemoryDiskItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    public static DiskData getDiskData(ItemStack stack) {
        DiskData data = stack.get(ModDataComponents.DISK_DATA.get());
        return data != null ? data : DiskData.EMPTY;
    }

    public static void setDiskData(ItemStack stack, DiskData data) {
        stack.set(ModDataComponents.DISK_DATA.get(), data);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        DiskData data = getDiskData(stack);
        tooltip.add(Component.literal("Etiqueta: " + data.label()).withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.literal("Arquivos: " + data.files().size()).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Insira em um Drive de Disco ao lado do Computador")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
