package br.com.irmandade.saves.eclipse;

import br.com.irmandade.imdd.dynamic.DynamicState;
import br.com.irmandade.imdd.net.DynamicChoosePayload;
import br.com.irmandade.saves.api.PerGroup;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** Ligação com o Eclipse; só é carregada quando ele está instalado. */
public final class Ponte {
    private Ponte() {}

    public static void init() {
        // a API do mod de mundos passa a guardar os campos da dinâmica separados por mundo
        PerGroup.statics(DynamicState.class);

        // troca o recebedor do clique na tela para ele agir no mundo de quem clicou
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            ServerPlayNetworking.unregisterGlobalReceiver(DynamicChoosePayload.TYPE.id());
            ServerPlayNetworking.registerGlobalReceiver(DynamicChoosePayload.TYPE, (payload, context) -> {
                ServerPlayer p = context.player();
                PerGroup.runFor(p, () -> {
                    Contexto.carregar(server);
                    if (!DynamicState.isAdmin(p) || !DynamicState.ALL.contains(payload.id()) || DynamicState.isOnly(payload.id())) return;
                    DynamicState.switchTo(server, payload.id(), p.getName().getString());
                });
            });
        });

        // reabre a tela para ADMs em mundos novos (o Eclipse só confere o principal)
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 40 != 0) return;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) PerGroup.runFor(p, () -> {
                if (PerGroup.current().equals("main")) return;
                Contexto.carregar(server);
                if (!DynamicState.isSet() && DynamicState.isAdmin(p)) DynamicState.sendOpen(p, false);
            });
        });
    }
}
