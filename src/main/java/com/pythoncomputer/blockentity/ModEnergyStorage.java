package com.pythoncomputer.blockentity;

import net.neoforged.neoforge.energy.EnergyStorage;

public class ModEnergyStorage extends EnergyStorage {
    private final Runnable onChanged;

    public ModEnergyStorage(int capacity, int maxReceive, int maxExtract, Runnable onChanged) {
        super(capacity, maxReceive, maxExtract);
        this.onChanged = onChanged;
    }

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        int received = super.receiveEnergy(toReceive, simulate);
        if (received > 0 && !simulate && onChanged != null) {
            onChanged.run();
        }
        return received;
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        int extracted = super.extractEnergy(toExtract, simulate);
        if (extracted > 0 && !simulate && onChanged != null) {
            onChanged.run();
        }
        return extracted;
    }

    public int consumeInternal(int amount) {
        int taken = Math.min(this.energy, Math.max(0, amount));
        if (taken > 0) {
            this.energy -= taken;
            if (onChanged != null) onChanged.run();
        }
        return taken;
    }

    public void setEnergy(int amount) {
        this.energy = Math.max(0, Math.min(this.capacity, amount));
    }
}
