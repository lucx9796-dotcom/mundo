package br.com.irmandade.saves.core;

import java.util.regex.Pattern;

/** Ids de grupo e a correspondência entre dimensões e grupos. */
public final class Groups {
    /** Grupo do mundo que já existia: usa as dimensões e arquivos vanilla, sem mover nada. */
    public static final String MAIN = "principal";
    public static final String NAMESPACE = "saves";
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,32}");

    private Groups() {}

    public static boolean isValidNewId(String id) {
        return id != null && ID.matcher(id).matches() && !id.equals(MAIN);
    }

    /** role: overworld, the_nether ou the_end. */
    public static String dimensionId(String group, String role) {
        return group.equals(MAIN) ? "minecraft:" + role : NAMESPACE + ":" + group + "/" + role;
    }

    /** Qualquer dimensão que não seja de um grupo (vanilla ou de datapack) pertence ao principal. */
    public static String groupOf(String dimensionId) {
        if (!dimensionId.startsWith(NAMESPACE + ":")) return MAIN;
        int slash = dimensionId.indexOf('/');
        return slash < 0 ? MAIN : dimensionId.substring(NAMESPACE.length() + 1, slash);
    }

    /** "saves:x/the_nether" vira "minecraft:the_nether"; o resto não muda. */
    public static String canonical(String dimensionId) {
        return groupOf(dimensionId).equals(MAIN) ? dimensionId : "minecraft:" + dimensionId.substring(dimensionId.indexOf('/') + 1);
    }

    public static boolean isVanillaDimension(String id) {
        return id.equals("minecraft:overworld") || id.equals("minecraft:the_nether") || id.equals("minecraft:the_end");
    }
}
