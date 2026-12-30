package br.com.irmandade.saves;

import br.com.irmandade.saves.mixin.PlayerListAccessor;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Troca de grupo: o jogador volta à fase de configuração. O vanilla salva tudo nos arquivos do grupo
 * atual e recarrega do destino. Nada é copiado entre grupos, então não há como duplicar.
 */
public final class Transfer {
    private static final Map<UUID, String> QUEUE = new LinkedHashMap<>();

    private Transfer() {}

    /** Executa no fim do tick, fora do processamento do comando. */
    public static void queue(UUID player, String group) { QUEUE.put(player, group); }

    static void tick(MinecraftServer server) {
        if (QUEUE.isEmpty()) return;
        Map<UUID, String> work = new LinkedHashMap<>(QUEUE);
        QUEUE.clear();
        work.forEach((id, group) -> {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || !p.isAlive() || SavesMod.groupOf(p.level()).equals(group) || !SavesMod.store().exists(group) || !Worlds.isOpen(group)) return;
            try {
                var oldConnection = p.connection;
                ServerPlayNetworking.reconfigure(p);   // salva e remove o jogador aqui, ainda no grupo de origem
                ((Leaving) oldConnection).saves$markLeft();
                PlayerListAccessor list = (PlayerListAccessor) server.getPlayerList();
                list.saves$stats().remove(id);
                list.saves$advancements().remove(id);
                SavesMod.store().assign(id, group);    // ponto de confirmação
            } catch (Exception e) {
                SavesMod.LOG.error("Troca de {} para {} falhou; o jogador permanece no grupo de origem", id, group, e);
                p.connection.disconnect(Component.literal("Não foi possível trocar de mundo. Entre novamente."));
            }
        });
    }
}
