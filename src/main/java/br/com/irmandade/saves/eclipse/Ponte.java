package br.com.irmandade.saves.eclipse;

import br.com.irmandade.saves.api.PerGroup;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Ligação com o Eclipse; só é carregada quando ele está instalado. */
public final class Ponte {
    private Ponte() {}

    public static void init() {
        // a API do mod de mundos passa a guardar os campos da dinâmica separados por mundo
        PerGroup.statics(Eclipse.type("dynamic.DynamicState"));

        // troca o recebedor do clique na tela para ele agir no mundo de quem clicou
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            CustomPacketPayload.Type<CustomPacketPayload> type = tipoDoClique();
            ServerPlayNetworking.unregisterGlobalReceiver(type.id());
            ServerPlayNetworking.registerGlobalReceiver(type, (payload, context) -> {
                ServerPlayer p = context.player();
                String id = idDe(payload);
                PerGroup.runFor(p, () -> {
                    Contexto.carregar(server);
                    // o switchTo do Eclipse já recusa id inválido e dinâmica repetida
                    if ((boolean) Eclipse.dynamic("isAdmin", p))
                        Eclipse.dynamic("switchTo", server, id, p.getName().getString());
                });
            });
        });

        // reabre a tela para ADMs em mundos novos (o Eclipse só confere o principal)
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 40 != 0) return;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) PerGroup.runFor(p, () -> {
                if (PerGroup.current().equals("main")) return;
                Contexto.carregar(server);
                if (!(boolean) Eclipse.dynamic("isSet") && (boolean) Eclipse.dynamic("isAdmin", p)) Eclipse.dynamic("sendOpen", p, false);
            });
        });
    }

    @SuppressWarnings("unchecked")
    private static CustomPacketPayload.Type<CustomPacketPayload> tipoDoClique() {
        try { return (CustomPacketPayload.Type<CustomPacketPayload>) Eclipse.type("net.DynamicChoosePayload").getField("TYPE").get(null); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException("versão do Eclipse incompatível", e); }
    }

    private static String idDe(CustomPacketPayload payload) {
        try { return (String) payload.getClass().getMethod("id").invoke(payload); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException("versão do Eclipse incompatível", e); }
    }
}
