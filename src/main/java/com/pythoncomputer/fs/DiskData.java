package com.pythoncomputer.fs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record DiskData(String label, Map<String, String> files, List<String> dirs) {
    public static final DiskData EMPTY = new DiskData("Disco Sem Nome", Map.of(), List.of());

    public static final Codec<DiskData> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            Codec.STRING.fieldOf("label").forGetter(DiskData::label),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).fieldOf("files").forGetter(DiskData::files),
            Codec.STRING.listOf().fieldOf("dirs").forGetter(DiskData::dirs)
    ).apply(inst, DiskData::new));

    public static final StreamCodec<ByteBuf, DiskData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, DiskData::label,
            ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8), DiskData::files,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), DiskData::dirs,
            DiskData::new
    );

    public VirtualFileSystem toVfs() {
        return new VirtualFileSystem(files, dirs);
    }

    public static DiskData fromVfs(String label, VirtualFileSystem vfs) {
        return new DiskData(
                label == null || label.isBlank() ? "Disco Sem Nome" : label,
                new LinkedHashMap<>(vfs.getFilesMap()),
                new ArrayList<>(vfs.getDirsList())
        );
    }
}
