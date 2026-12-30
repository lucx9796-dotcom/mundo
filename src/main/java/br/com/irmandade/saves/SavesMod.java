package br.com.irmandade.saves;

import br.com.irmandade.saves.core.Groups;
import br.com.irmandade.saves.core.Scopes;
import br.com.irmandade.saves.core.Store;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;

public class SavesMod implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("saves");
    public static final Identifier EARLY = Identifier.fromNamespaceAndPath("saves", "early");
    private static final Identifier LATE = Identifier.fromNamespaceAndPath("saves", "late");
    private static Store store;

    public static Store store() {
        if (store == null) throw new IllegalStateException("saves ainda não carregado");
        return store;
    }

    public static boolean ready() { return store != null; }

    public static String groupOf(Level level) {
        return Groups.groupOf(level.dimension().identifier().toString());
    }

    @Override
    public void onInitialize() {
        SavesConfig.load();
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("imdd")) br.com.irmandade.saves.eclipse.Ponte.init();
        // antes de qualquer outro mod: grupos prontos quando o Eclipse carregar o estado
        ServerLifecycleEvents.SERVER_STARTED.addPhaseOrdering(EARLY, Event.DEFAULT_PHASE);
        ServerLifecycleEvents.SERVER_STARTED.register(EARLY, SavesMod::start);
        ServerTickEvents.END_SERVER_TICK.register(Transfer::tick);
        ServerTickEvents.END_SERVER_TICK.register(Lifecycle::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            // rede de segurança: entidade e registro em grupos diferentes nunca podem jogar
            if (!groupOf(handler.player.level()).equals(store().groupOfPlayer(handler.player.getUUID())))
                handler.disconnect(Component.literal("O grupo mudou enquanto você entrava. Entre novamente."));
        });
        ServerTickEvents.END_SERVER_TICK.register(s -> { if (s.getTickCount() % 1200 == 0) { Worlds.saveClocks(s); GroupState.saveAll(); } });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> { Worlds.saveClocks(s); GroupState.saveAll(); });
        // depois de todos: envolve também os comandos de outros mods
        CommandRegistrationCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, LATE);
        CommandRegistrationCallback.EVENT.register((d, access, env) -> WorldCommand.register(d));
        CommandRegistrationCallback.EVENT.register(LATE, (d, access, env) -> CommandGuard.wrap(d));
    }

    /** Falha fechado: se um grupo não carregar, o servidor não sobe (ninguém cai no mundo errado). */
    private static void start(MinecraftServer server) {
        try {
            store = Store.open(server.getWorldPath(LevelResource.ROOT).resolve("saves_groups"));
        } catch (IOException e) {
            throw new UncheckedIOException("saves: registro ilegível", e);
        }
        Worlds.reset();
        Scopes.run(Groups.MAIN, () -> store.groups().stream().filter(g -> !store.isUnloaded(g.id())).forEach(g -> Worlds.open(server, g)));
        LOG.info("saves: {} grupo(s) além do principal", store.groups().size());
    }
}
