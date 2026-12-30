package br.com.irmandade.saves.core;

/** Regra de qual alvo um comando pode alcançar. Vale também para operadores. */
public final class Boundary {
    public enum Kind {
        /** tp/teleport */ TELEPORT,
        /** kill, clear, item, xp... */ ISOLATED,
        /** give/effect */ CROSS_WITH_PERMISSION
    }

    private Boundary() {}

    /**
     * @param actorGroup grupo da entidade que executa (null para console, bloco de comando e função)
     * @param levelGroup grupo da dimensão onde o comando está sendo executado
     */
    public static boolean allows(Kind kind, String actorGroup, String levelGroup, String targetGroup, boolean mayCross) {
        if (kind == Kind.CROSS_WITH_PERMISSION && mayCross) return true;
        // sem entidade executando, o tp é contido pelo bloqueio de teleporte (alvo e destino no mesmo grupo)
        if (kind == Kind.TELEPORT && actorGroup == null) return true;
        return targetGroup.equals(levelGroup) && (actorGroup == null || actorGroup.equals(levelGroup));
    }
}
