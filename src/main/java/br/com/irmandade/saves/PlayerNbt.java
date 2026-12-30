package br.com.irmandade.saves;

import br.com.irmandade.saves.core.Groups;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Optional;

/** Garante que os dados carregados de um jogador de grupo apontem só para dimensões do próprio grupo. */
public final class PlayerNbt {
    private PlayerNbt() {}

    public static Optional<CompoundTag> forGroup(MinecraftServer server, String group, Optional<CompoundTag> loaded) {
        CompoundTag tag = loaded.orElseGet(() -> {
            CompoundTag t = new CompoundTag();
            NbtUtils.addCurrentDataVersion(t);
            return t;
        });
        remap(tag, group);   // saves importados trazem "minecraft:overworld" etc.
        if (!Groups.groupOf(tag.getStringOr("Dimension", "")).equals(group)) {
            BlockPos p = Worlds.spawn(server, group);
            tag.putString("Dimension", Groups.dimensionId(group, "overworld"));
            ListTag pos = new ListTag();
            pos.add(DoubleTag.valueOf(p.getX() + 0.5));
            pos.add(DoubleTag.valueOf(p.getY()));
            pos.add(DoubleTag.valueOf(p.getZ() + 0.5));
            tag.put("Pos", pos);
        }
        return Optional.of(tag);
    }

    private static void remap(Tag node, String group) {
        if (node instanceof CompoundTag c) {
            for (String key : new ArrayList<>(c.keySet())) {
                Tag child = c.get(key);
                if (child instanceof StringTag(String v) && key.toLowerCase().endsWith("dimension") && Groups.isVanillaDimension(v)) {
                    c.putString(key, Groups.dimensionId(group, v.substring("minecraft:".length())));
                } else {
                    remap(child, group);
                }
            }
        } else if (node instanceof ListTag list) {
            list.forEach(t -> remap(t, group));
        }
    }
}
