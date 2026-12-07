package com.pythoncomputer.blockentity;

import com.pythoncomputer.block.WirelessRedstoneRelayBlock;
import com.pythoncomputer.registry.ModBlockEntities;
import com.pythoncomputer.wireless.WirelessRelaySavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class WirelessRedstoneRelayBlockEntity extends BlockEntity {
    private int relayId = 0;
    private int outputSignal = 0;

    public WirelessRedstoneRelayBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WIRELESS_RELAY_BE.get(), pos, state);
    }

    public int getRelayId() {
        return relayId;
    }

    public void ensureRegistered(ServerLevel level) {
        WirelessRelaySavedData data = WirelessRelaySavedData.get(level.getServer());
        GlobalPos gp = GlobalPos.of(level.dimension(), worldPosition);
        if (relayId <= 0) {
            relayId = data.allocateId(gp);
            setChanged();
        } else {
            data.register(relayId, gp);
        }
    }

    public void unregister(ServerLevel level) {
        if (relayId > 0) {
            WirelessRelaySavedData.get(level.getServer()).unregister(relayId, worldPosition);
        }
    }

    public int getOutputSignal() {
        return outputSignal;
    }

    public void setOutputSignal(int value) {
        int clamped = Math.max(0, Math.min(15, value));
        if (this.outputSignal != clamped) {
            this.outputSignal = clamped;
            setChanged();
            if (level != null && !level.isClientSide) {
                level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
                updateActiveState();
            }
        }
    }

    public int getInputSignal() {
        if (level == null) return 0;
        return level.getBestNeighborSignal(worldPosition);
    }

    public void updateActiveState() {
        if (level == null || level.isClientSide) return;
        boolean active = outputSignal > 0 || getInputSignal() > 0;
        BlockState st = getBlockState();
        if (st.getBlock() instanceof WirelessRedstoneRelayBlock && st.getValue(WirelessRedstoneRelayBlock.ACTIVE) != active) {
            level.setBlock(worldPosition, st.setValue(WirelessRedstoneRelayBlock.ACTIVE, active), Block.UPDATE_ALL);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, WirelessRedstoneRelayBlockEntity be) {
        if (level instanceof ServerLevel sl) {
            if (be.relayId <= 0) {
                be.ensureRegistered(sl);
            }
            be.updateActiveState();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("RelayId", relayId);
        tag.putInt("OutputSignal", outputSignal);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        relayId = tag.getInt("RelayId");
        outputSignal = Math.max(0, Math.min(15, tag.getInt("OutputSignal")));
    }
}
