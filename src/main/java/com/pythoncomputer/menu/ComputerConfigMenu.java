package com.pythoncomputer.menu;

import com.pythoncomputer.blockentity.ComputerBlockEntity;
import com.pythoncomputer.item.MemoryDiskItem;
import com.pythoncomputer.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class ComputerConfigMenu extends AbstractContainerMenu {
    private final BlockPos computerPos;
    private final Container diskContainer;
    @Nullable
    private final ComputerBlockEntity blockEntity;

    public ComputerConfigMenu(int containerId, Inventory playerInv, FriendlyByteBuf extraData) {
        this(containerId, playerInv, readBlockEntity(playerInv, extraData), extraData.readBlockPos());
    }

    public ComputerConfigMenu(int containerId, Inventory playerInv, ComputerBlockEntity be) {
        this(containerId, playerInv, be, be.getBlockPos());
    }

    private ComputerConfigMenu(int containerId, Inventory playerInv, @Nullable ComputerBlockEntity be, BlockPos pos) {
        super(ModMenus.COMPUTER_CONFIG_MENU.get(), containerId);
        this.blockEntity = be;
        this.computerPos = pos;
        this.diskContainer = be != null ? be.getDiskContainer() : new SimpleContainer(1);

        // Slot 0: Memory Disk slot inside the Computer
        addSlot(new Slot(diskContainer, 0, 26, 40) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.getItem() instanceof MemoryDiskItem;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });

        // Player inventory (3x9)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInv, col + row * 9 + 9, 8 + col * 18, 98 + row * 18));
            }
        }

        // Player hotbar (9)
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInv, col, 8 + col * 18, 156));
        }
    }

    private static @Nullable ComputerBlockEntity readBlockEntity(Inventory inv, FriendlyByteBuf buf) {
        int readerIdx = buf.readerIndex();
        BlockPos pos = buf.readBlockPos();
        buf.readerIndex(readerIdx);
        if (inv.player.level().getBlockEntity(pos) instanceof ComputerBlockEntity be) {
            return be;
        }
        return null;
    }

    public BlockPos getComputerPos() {
        return computerPos;
    }

    @Nullable
    public ComputerBlockEntity getBlockEntity() {
        return blockEntity;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;

        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index == 0) {
            if (!moveItemStackTo(stack, 1, 37, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (stack.getItem() instanceof MemoryDiskItem) {
                if (!moveItemStackTo(stack, 0, 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return diskContainer.stillValid(player);
    }
}
