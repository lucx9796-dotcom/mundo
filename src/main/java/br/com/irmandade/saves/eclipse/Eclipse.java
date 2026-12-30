package br.com.irmandade.saves.eclipse;

import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;

/** Acesso ao Eclipse por reflexão: este mod compila sem o jar dele. */
public final class Eclipse {
    private Eclipse() {}

    static Class<?> type(String name) {
        try { return Class.forName("br.com.irmandade.imdd." + name); }
        catch (ClassNotFoundException e) { throw new IllegalStateException("versão do Eclipse incompatível: " + name, e); }
    }

    /** Chama um método público estático do DynamicState, escolhido pelo nome e pelos argumentos. */
    public static Object dynamic(String name, Object... args) {
        var method = Arrays.stream(type("dynamic.DynamicState").getMethods())
                .filter(m -> m.getName().equals(name) && m.getParameterCount() == args.length)
                // switchTo tem duas versões: usamos a que recebe o id como texto
                .filter(m -> !name.equals("switchTo") || m.getParameterTypes()[1] == String.class)
                .findFirst().orElseThrow(() -> new IllegalStateException("versão do Eclipse incompatível: " + name));
        try { return method.invoke(null, args); }
        catch (IllegalAccessException | InvocationTargetException e) { throw new IllegalStateException("falha no Eclipse: " + name, e); }
    }
}
