package br.com.irmandade.saves;

import br.com.irmandade.saves.api.PerGroup;
import br.com.irmandade.saves.core.Groups;
import br.com.irmandade.saves.core.Scopes;
import br.com.irmandade.saves.core.Store;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/** load, unload, save e delete de grupos. Unload e delete levam vários ticks. */
public final class Lifecycle {
    private static final int TIMEOUT = 20 * 30;

    private static final class Job {
        final boolean delete;
        final CommandSourceStack source;
        List<ServerLevel> levels;   // preenchido quando os jogadores já saíram
        int ticks;
        Job(boolean delete, CommandSourceStack source) { this.delete = delete; this.source = source; }
    }

    private static final Map<String, Job> JOBS = new LinkedHashMap<>();

    private Lifecycle() {}

    public static boolean busy(String group) { return JOBS.containsKey(group); }

    static void load(MinecraftServer server, String group) throws IOException {
        Store store = SavesMod.store();
        if (busy(group)) throw new IOException("há uma operação em andamento neste grupo");
        if (!store.isUnloaded(group)) throw new IOException("o grupo já está carregado");
        Worlds.open(server, store.group(group));
        store.setUnloaded(group, false);
        PerGroup.groupAdded(server, group);
    }

    static void unload(CommandSourceStack source, String group, boolean delete) throws IOException {
        Store store = SavesMod.store();
        if (busy(group)) throw new IOException("há uma operação em andamento neste grupo");
        if (store.isUnloaded(group)) {
            if (!delete) throw new IOException("o grupo já está descarregado");
            trash(source, group);
            return;
        }
        MinecraftServer server = source.getServer();
        if (server.getPlayerList().getPlayers().stream().anyMatch(p -> !p.isAlive() && SavesMod.groupOf(p.level()).equals(group)))
            throw new IOException("há jogador morto na tela de renascimento neste grupo");
        JOBS.put(group, new Job(delete, source));
    }

    static void save(MinecraftServer server, String group) throws IOException {
        server.getPlayerList().saveAll();
        if (!group.equals(Groups.MAIN)) {
            if (SavesMod.store().isUnloaded(group) || busy(group)) throw new IOException("o grupo não está carregado");
            GroupState.of(group).saveDifficultyAndWeather();
            Worlds.saveClocks(server);
        }
        PerGroup.flush(server, group);
        for (ServerLevel level : Worlds.levels(server, group)) level.save(null, true, false);
    }

    static void tick(MinecraftServer server) {
        for (Iterator<Map.Entry<String, Job>> it = JOBS.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            String group = entry.getKey();
            Job job = entry.getValue();
            try {
                if (job.levels == null) {
                    if (drain(server, group, job)) detach(server, group, job);
                } else if (Worlds.levels(server, group).isEmpty()) {
                    finish(group, job);
                    it.remove();
                } else if (++job.ticks == TIMEOUT) {
                    say(job.source, "O grupo " + group + " ainda está descarregando; veja o log.");
                }
            } catch (Exception e) {
                SavesMod.LOG.error("Falha ao descarregar {}", group, e);
                say(job.source, "Falha ao descarregar " + group + ": " + e.getMessage());
                it.remove();
            }
        }
    }

    /** Manda todos ao principal. true quando o grupo está vazio há 5 segundos. */
    private static boolean drain(MinecraftServer server, String group, Job job) throws IOException {
        boolean occupied = false;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!SavesMod.groupOf(p.level()).equals(group) && !SavesMod.store().groupOfPlayer(p.getUUID()).equals(group)) continue;
            occupied = true;
            Transfer.queue(p.getUUID(), Groups.MAIN);
        }
        job.ticks++;
        if (occupied) {
            if (job.ticks > TIMEOUT) throw new IOException("não foi possível retirar todos os jogadores");
            return false;
        }
        return job.ticks >= 100;
    }

    private static void detach(MinecraftServer server, String group, Job job) throws IOException {
        Store store = SavesMod.store();
        GroupState.of(group).saveDifficultyAndWeather();
        Worlds.saveClocks(server);
        PerGroup.flush(server, group);
        store.evict(group);
        store.setUnloaded(group, true);
        job.levels = Worlds.levels(server, group);
        job.ticks = 0;
        Worlds.close(group);
    }

    private static void finish(String group, Job job) throws IOException {
        for (ServerLevel level : job.levels) {
            try { level.close(); }
            catch (Exception e) { SavesMod.LOG.warn("Falha ao fechar {}", level.dimension().identifier(), e); }
        }
        Scopes.forget(group);
        GroupState.remove(group);
        if (job.delete) trash(job.source, group);
        else say(job.source, "Grupo " + group + " descarregado.");
    }

    private static void trash(CommandSourceStack source, String group) throws IOException {
        Path bin = SavesMod.store().trash(group, Worlds.directory(source.getServer(), group));
        say(source, "Grupo " + group + " removido. Os arquivos foram para " + bin);
    }

    private static void say(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), true);
    }
}
