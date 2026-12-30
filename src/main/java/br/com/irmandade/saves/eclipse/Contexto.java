package br.com.irmandade.saves.eclipse;

import net.minecraft.server.MinecraftServer;

/** Implementado pelo mixin: lê a dinâmica do mundo atual no primeiro uso. */
public final class Contexto {
    public static java.util.function.Consumer<MinecraftServer> loader;

    private Contexto() {}

    static void carregar(MinecraftServer server) {
        if (loader != null) loader.accept(server);
    }
}
