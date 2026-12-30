package br.com.irmandade.saves;

import br.com.irmandade.saves.core.Groups;
import br.com.irmandade.saves.core.Store;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.clock.ClockState;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.storage.LevelResource;
import xyz.nucleoid.fantasy.Fantasy;
import xyz.nucleoid.fantasy.RuntimeLevelConfig;
import xyz.nucleoid.fantasy.RuntimeLevelHandle;
import xyz.nucleoid.fantasy.ServerClockManagerExtension;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Worlds {
    /** Grupos com mundos abertos e estado ativo. */
    private static final Map<String, List<RuntimeLevelHandle>> OPEN = new HashMap<>();

    private Worlds() {}

    public static boolean isOpen(String group) { return group.equals(Groups.MAIN) || OPEN.containsKey(group); }

    static void reset() { OPEN.clear(); }

    public static List<ServerLevel> levels(MinecraftServer server, String group) {
        List<ServerLevel> out = new ArrayList<>();
        for (ServerLevel l : server.getAllLevels()) if (SavesMod.groupOf(l).equals(group)) out.add(l);
        return out;
    }

    public static Path directory(MinecraftServer server, String group) {
        return server.getWorldPath(LevelResource.ROOT).resolve("dimensions").resolve(Groups.NAMESPACE).resolve(group);
    }

    static void close(String group) {
        List<RuntimeLevelHandle> handles = OPEN.remove(group);
        if (handles != null) handles.forEach(RuntimeLevelHandle::unload);
    }

    public static ResourceKey<Level> key(String group, String role) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.parse(Groups.dimensionId(group, role)));
    }

    public static WorldDimensions dimensions(MinecraftServer server, String preset) {
        return server.registryAccess().lookupOrThrow(Registries.WORLD_PRESET)
                .getOrThrow(ResourceKey.create(Registries.WORLD_PRESET, Identifier.parse(preset)))
                .value().createWorldDimensions();
    }

    public static void open(MinecraftServer server, Store.Group g) {
        WorldDimensions dims = dimensions(server, g.preset());
        GroupState state = GroupState.create(server, g.id());
        List<RuntimeLevelHandle> handles = new ArrayList<>();
        OPEN.put(g.id(), handles);
        handles.add(open(server, g, state, "overworld", dims.get(LevelStem.OVERWORLD).orElseThrow()));
        handles.add(open(server, g, state, "the_nether", dims.get(LevelStem.NETHER).orElseThrow()));
        handles.add(open(server, g, state, "the_end", dims.get(LevelStem.END).orElseThrow()));
        state.applyRules(server, handles.stream().map(RuntimeLevelHandle::asLevel).toList());
    }

    private static RuntimeLevelHandle open(MinecraftServer server, Store.Group g, GroupState state, String role, LevelStem stem) {
        RuntimeLevelConfig config = new RuntimeLevelConfig()
                .setDimensionType(stem.type())
                .setGenerator(stem.generator())
                .setSeed(g.seed())
                .setFlat(g.preset().equals("minecraft:flat") && role.equals("overworld"))
                // Nether/End seguem o relógio do principal
                .setMirrorOverworldClocks(true);
        if (role.equals("overworld")) {   // cada grupo tem seu dia/noite
            config.setMirrorOverworldClocks(false).setShouldTickTime(true);
            readClocks(g.id()).forEach((clock, ticks) -> config.setClockTime(
                    ResourceKey.create(Registries.WORLD_CLOCK, Identifier.parse(clock)), new ClockState(ticks, 0, 1, false)));
        }
        state.configure(config);
        SeedContext.seed = g.seed();
        try {
            return Fantasy.get(server).getOrOpenPersistentLevel(Identifier.parse(Groups.dimensionId(g.id(), role)), config);
        } finally {
            SeedContext.seed = null;
        }
    }

    private static Map<String, Long> readClocks(String group) {
        try { return SavesMod.store().clocks(group); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    static void saveClocks(MinecraftServer server) {
        for (Store.Group g : SavesMod.store().groups()) {
            ServerLevel level = server.getLevel(key(g.id(), "overworld"));
            if (level == null || !isOpen(g.id())) continue;
            Map<String, Long> ticks = new HashMap<>();
            // ServerClockInstance não é visível fora do ServerClockManager: leitura por reflexão (nomes não ofuscados)
            Map<?, ?> clocks = ((ServerClockManagerExtension) level.clockManager()).fantasy$getClocks();
            clocks.forEach((holder, clock) -> ((Holder<?>) holder).unwrapKey().ifPresent(k -> ticks.put(k.identifier().toString(), totalTicks(clock))));
            try { SavesMod.store().saveClocks(g.id(), ticks); }
            catch (IOException e) { SavesMod.LOG.error("Falha ao salvar o relógio de {}", g.id(), e); }
        }
    }

    private static long totalTicks(Object clock) {
        try {
            var method = clock.getClass().getDeclaredMethod("totalTicks");
            method.setAccessible(true);
            return (long) method.invoke(clock);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Spawn do grupo: o definido por /world setspawn, ou a superfície em 0,0. */
    public static BlockPos spawn(MinecraftServer server, String group) {
        int[] s = SavesMod.store().group(group).spawn();
        if (s != null) return new BlockPos(s[0], s[1], s[2]);
        ServerLevel level = server.getLevel(key(group, "overworld"));
        level.getChunk(0, 0);
        return new BlockPos(0, Math.max(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0), level.getSeaLevel()), 0);
    }
}
