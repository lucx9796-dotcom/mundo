package br.com.irmandade.saves.api;

import br.com.irmandade.saves.SavesMod;
import br.com.irmandade.saves.core.Groups;
import br.com.irmandade.saves.core.Scopes;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** API para mods que guardam estado (usada pelo Eclipse): tudo se refere ao grupo do contexto atual. */
public final class PerGroup {
    private static final List<Object> STARTED = new ArrayList<>();
    private static final List<Object> STOPPING = new ArrayList<>();

    private PerGroup() {}

    public static String current() { return Scopes.current(); }
    public static <K, V> Map<K, V> map(Supplier<Map<K, V>> f) { return Scopes.map(f); }
    public static <E> Set<E> set(Supplier<Set<E>> f) { return Scopes.set(f); }
    public static <E> List<E> list(Supplier<List<E>> f) { return Scopes.list(f); }
    public static void statics(Class<?> c) { Scopes.statics(c); }

    public static void runFor(Entity entity, Runnable body) { Scopes.run(SavesMod.groupOf(entity.level()), body); }

    public static Predicate<CommandSourceStack> req(Predicate<CommandSourceStack> p) {
        return src -> Scopes.call(SavesMod.groupOf(src.getLevel()), () -> p.test(src));
    }

    /**
     * Registra um listener que roda no grupo do jogador/entidade/mundo do evento;
     * eventos só de servidor (tick, início, parada) rodam uma vez por grupo.
     */
    @SuppressWarnings("unchecked")
    public static <T> void on(Event<T> event, T handler) {
        Class<?> type = handler.getClass().getInterfaces()[0];
        T proxy = (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> {
            if (method.getDeclaringClass() == Object.class) return method.invoke(handler, args);
            Supplier<Object> call = () -> {
                try { return method.invoke(handler, args); }
                catch (InvocationTargetException e) { throw sneaky(e.getCause()); }
                catch (IllegalAccessException e) { throw new IllegalStateException(e); }
            };
            if (args != null) for (Object a : args) {
                if (a instanceof Entity e) return Scopes.call(SavesMod.groupOf(e.level()), call);
                if (a instanceof ServerGamePacketListenerImpl h) return Scopes.call(SavesMod.groupOf(h.player.level()), call);
                if (a instanceof Level l) return Scopes.call(SavesMod.groupOf(l), call);
            }
            for (String group : allGroups()) Scopes.run(group, call::get);
            return null;
        });
        if ((Object) event == ServerLifecycleEvents.SERVER_STARTED) STARTED.add(handler);   // o original: o proxy repetiria para todos os grupos
        if ((Object) event == ServerLifecycleEvents.SERVER_STOPPING) STOPPING.add(handler);
        event.register(proxy);
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> RuntimeException sneaky(Throwable t) throws E { throw (E) t; }

    private static List<String> allGroups() {
        List<String> out = new ArrayList<>(List.of(Groups.MAIN));
        if (SavesMod.ready()) SavesMod.store().groups().forEach(g -> { if (br.com.irmandade.saves.Worlds.isOpen(g.id())) out.add(g.id()); });
        return out;
    }

    /** Grupo criado com o servidor ligado: executa os carregamentos para ele. */
    public static void groupAdded(MinecraftServer server, String group) {
        Scopes.run(group, () -> STARTED.forEach(h -> ((ServerLifecycleEvents.ServerStarted) h).onServerStarted(server)));
    }

    /** Os handlers de parada do Eclipse só salvam: servem para gravar o estado de um grupo a quente. */
    public static void flush(MinecraftServer server, String group) {
        Scopes.run(group, () -> STOPPING.forEach(h -> ((ServerLifecycleEvents.ServerStopping) h).onServerStopping(server)));
    }

    private static boolean here(Level level) { return SavesMod.groupOf(level).equals(current()); }

    public static List<ServerPlayer> players(MinecraftServer s) {
        return s.getPlayerList().getPlayers().stream().filter(p -> here(p.level())).toList();
    }

    public static ServerPlayer player(MinecraftServer s, UUID id) {
        ServerPlayer p = s.getPlayerList().getPlayer(id);
        return p != null && here(p.level()) ? p : null;
    }

    public static ServerPlayer playerByName(MinecraftServer s, String name) {
        ServerPlayer p = s.getPlayerList().getPlayerByName(name);
        return p != null && here(p.level()) ? p : null;
    }

    public static void broadcast(MinecraftServer s, Component message, boolean overlay) {
        players(s).forEach(p -> { if (overlay) p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket(message)); else p.sendSystemMessage(message); });
    }

    public static List<ServerLevel> levels(MinecraftServer s) {
        List<ServerLevel> out = new ArrayList<>();
        for (ServerLevel l : s.getAllLevels()) if (here(l)) out.add(l);
        return out;
    }

    /** Recebe a chave vanilla (Level.END...) e devolve o mundo correspondente do grupo atual. */
    public static ServerLevel level(MinecraftServer s, ResourceKey<Level> key) {
        String id = key.identifier().toString();
        if (current().equals(Groups.MAIN) || !Groups.isVanillaDimension(id)) return s.getLevel(key);
        for (ServerLevel l : s.getAllLevels())
            if (l.dimension().identifier().toString().equals(Groups.dimensionId(current(), id.substring("minecraft:".length())))) return l;
        return null;
    }

    public static ServerLevel overworld(MinecraftServer s) { return level(s, Level.OVERWORLD); }

    /** Chave vanilla equivalente, para comparações com Level.OVERWORLD/NETHER/END. */
    public static ResourceKey<Level> canon(Level level) {
        return switch (Groups.canonical(level.dimension().identifier().toString())) {
            case "minecraft:overworld" -> Level.OVERWORLD;
            case "minecraft:the_nether" -> Level.NETHER;
            case "minecraft:the_end" -> Level.END;
            default -> level.dimension();
        };
    }

    public static Path worldPath(MinecraftServer s, LevelResource resource) {
        if (current().equals(Groups.MAIN)) return s.getWorldPath(resource);
        Path dir = SavesMod.store().groupDir(current());
        if (resource == LevelResource.ROOT) return mkdirs(dir);
        if (resource == LevelResource.PLAYER_DATA_DIR) return dir.resolve("playerdata");
        if (resource == LevelResource.PLAYER_ADVANCEMENTS_DIR) return dir.resolve("advancements");
        if (resource == LevelResource.PLAYER_STATS_DIR) return dir.resolve("stats");
        throw new IllegalArgumentException("recurso sem pasta por grupo: " + resource);
    }

    /** Executa um comando interno no overworld do grupo atual, traduzindo "execute in minecraft:...". */
    public static void command(MinecraftServer s, String command) {
        if (!current().equals(Groups.MAIN)) for (String role : List.of("overworld", "the_nether", "the_end"))
            command = command.replace("execute in minecraft:" + role + " ", "execute in " + Groups.dimensionId(current(), role) + " ");
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withLevel(overworld(s)).withSuppressedOutput(), command);
    }

    /** Spawn do grupo atual, ou null no principal. */
    public static net.minecraft.core.BlockPos groupSpawn(MinecraftServer s) {
        return current().equals(Groups.MAIN) ? null : br.com.irmandade.saves.Worlds.spawn(s, current());
    }

    /** Se o jogador está num grupo criado, agenda a volta ao principal. */
    public static boolean returnToMain(ServerPlayer p) {
        if (SavesMod.groupOf(p.level()).equals(Groups.MAIN)) return false;
        br.com.irmandade.saves.Transfer.queue(p.getUUID(), Groups.MAIN);
        return true;
    }

    /** Pasta de configuração: a normal no principal; dentro do grupo nos demais. */
    public static Path configDir() {
        if (current().equals(Groups.MAIN)) return FabricLoader.getInstance().getConfigDir();
        Path dir = SavesMod.store().groupDir(current()).resolve("config");
        mkdirs(dir.resolve("imdd"));
        return dir;
    }

    private static Path mkdirs(Path dir) {
        try { return java.nio.file.Files.createDirectories(dir); }
        catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }
}
