package br.com.irmandade.saves.core;

/**
 * Executores especiais do vanilla (/function, /return, "execute if function") são reconhecidos por
 * "instanceof". Embrulhá-los num lambda quebraria o comando, então a guarda não os substitui.
 */
public final class Executors {
    public static final String VANILLA_PACKAGE = "net.minecraft.commands.execution.";

    private Executors() {}

    public static boolean isSpecial(Object executor, String packagePrefix) {
        for (Class<?> c = executor.getClass(); c != null; c = c.getSuperclass())
            if (implementsFrom(c, packagePrefix)) return true;
        return false;
    }

    private static boolean implementsFrom(Class<?> type, String prefix) {
        for (Class<?> i : type.getInterfaces())
            if (i.getName().startsWith(prefix) || implementsFrom(i, prefix)) return true;
        return false;
    }
}
