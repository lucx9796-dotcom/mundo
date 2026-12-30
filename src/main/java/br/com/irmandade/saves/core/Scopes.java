package br.com.irmandade.saves.core;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Supplier;

/**
 * Estado estático separado por grupo. Usado só pela thread do servidor.
 * Coleções "static final" viram proxies que apontam para a instância do grupo atual;
 * campos estáticos não-final de uma classe registrada são trocados a cada mudança de contexto.
 */
public final class Scopes {
    private static String current = Groups.MAIN;
    private static final List<Map<String, Object>> PROXIED = new ArrayList<>();
    private static final List<Field> FIELDS = new ArrayList<>();
    private static final Map<Field, Object> INITIAL = new HashMap<>();
    private static final Map<String, Map<Field, Object>> SAVED = new HashMap<>();

    private Scopes() {}

    public static String current() { return current; }

    public static <T> T call(String group, Supplier<T> body) {
        String previous = current;
        enter(group);
        try { return body.get(); } finally { enter(previous); }
    }

    public static void run(String group, Runnable body) {
        call(group, () -> { body.run(); return null; });
    }

    /** Descarta o estado em memória de um grupo descarregado; o próximo uso parte do zero. */
    public static void forget(String group) {
        if (group.equals(Groups.MAIN) || group.equals(current)) throw new IllegalStateException("grupo em uso: " + group);
        SAVED.remove(group);
        PROXIED.forEach(m -> m.remove(group));
    }

    /** Chamar num bloco static no FIM da classe (depois das inicializações). */
    public static void statics(Class<?> type) {
        for (Field f : type.getDeclaredFields()) {
            int m = f.getModifiers();
            if (!Modifier.isStatic(m) || Modifier.isFinal(m) || f.isSynthetic()) continue;
            f.setAccessible(true);
            FIELDS.add(f);
            INITIAL.put(f, get(f));
        }
    }

    @SuppressWarnings("unchecked")
    public static <K, V> Map<K, V> map(Supplier<Map<K, V>> factory) { return proxy(Map.class, factory); }
    @SuppressWarnings("unchecked")
    public static <E> Set<E> set(Supplier<Set<E>> factory) { return proxy(Set.class, factory); }
    @SuppressWarnings("unchecked")
    public static <E> List<E> list(Supplier<List<E>> factory) { return proxy(List.class, factory); }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Supplier<?> factory) {
        Map<String, Object> instances = new HashMap<>();
        PROXIED.add(instances);
        return (T) Proxy.newProxyInstance(Scopes.class.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> {
            Object target = instances.computeIfAbsent(current, g -> factory.get());
            try { return method.invoke(target, args); }
            catch (InvocationTargetException e) { throw e.getCause(); }
        });
    }

    private static void enter(String group) {
        if (group.equals(current)) return;
        Map<Field, Object> out = SAVED.computeIfAbsent(current, g -> new HashMap<>());
        for (Field f : FIELDS) out.put(f, get(f));
        current = group;
        Map<Field, Object> in = SAVED.computeIfAbsent(group, g -> new HashMap<>());
        for (Field f : FIELDS) set(f, in.containsKey(f) ? in.get(f) : fresh(INITIAL.get(f)));
    }

    /** Objetos mutáveis com construtor vazio (configurações) ganham uma instância nova por grupo. */
    private static Object fresh(Object initial) {
        if (initial == null || initial instanceof String || initial instanceof Number || initial instanceof Boolean || initial instanceof Enum<?>) return initial;
        try {
            Constructor<?> c = initial.getClass().getDeclaredConstructor();
            c.setAccessible(true);
            return c.newInstance();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return initial; // imutáveis como List.of()
        }
    }

    private static Object get(Field f) {
        try { return f.get(null); } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    private static void set(Field f, Object v) {
        try { f.set(null, v); } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }
}
