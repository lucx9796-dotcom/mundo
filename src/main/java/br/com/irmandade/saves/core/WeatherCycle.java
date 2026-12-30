package br.com.irmandade.saves.core;

import java.util.Properties;
import java.util.Random;

/** Clima próprio de um grupo (Java puro). Ciclo simplificado: limpo -> chuva ou tempestade -> limpo. */
public final class WeatherCycle {
    public enum Sky { CLEAR, RAIN, THUNDER }

    private Sky sky = Sky.CLEAR;
    private int ticksLeft;
    private float rain, thunder;

    public WeatherCycle(Random random) { ticksLeft = duration(Sky.CLEAR, random); }

    public Sky sky() { return sky; }
    public int ticksLeft() { return ticksLeft; }
    public float rain() { return rain; }
    public float thunder() { return thunder; }

    /** ticks <= 0: duração sorteada. */
    public void set(Sky next, int ticks, Random random) {
        sky = next;
        ticksLeft = ticks > 0 ? ticks : duration(next, random);
    }

    /** advance = gamerule de avanço do clima. A transição visual continua mesmo com ela desligada. */
    public void tick(boolean advance, Random random) {
        if (advance && --ticksLeft <= 0)
            set(sky != Sky.CLEAR ? Sky.CLEAR : random.nextInt(4) == 0 ? Sky.THUNDER : Sky.RAIN, 0, random);
        rain = approach(rain, sky == Sky.CLEAR ? 0f : 1f);
        thunder = approach(thunder, sky == Sky.THUNDER ? 1f : 0f);
    }

    private static float approach(float value, float target) {
        return value < target ? Math.min(target, value + 0.01f) : Math.max(target, value - 0.01f);
    }

    private static int duration(Sky s, Random r) {
        return switch (s) {
            case CLEAR -> 12000 + r.nextInt(168001);
            case RAIN -> 12000 + r.nextInt(12001);
            case THUNDER -> 3600 + r.nextInt(12001);
        };
    }

    public void write(Properties p) {
        p.setProperty("sky", sky.name());
        p.setProperty("ticks", Integer.toString(ticksLeft));
    }

    public void read(Properties p) {
        if (!p.containsKey("sky")) return;
        sky = Sky.valueOf(p.getProperty("sky"));
        ticksLeft = Integer.parseInt(p.getProperty("ticks"));
        rain = sky == Sky.CLEAR ? 0f : 1f;
        thunder = sky == Sky.THUNDER ? 1f : 0f;
    }
}
