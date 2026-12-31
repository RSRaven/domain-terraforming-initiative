package dti.logic;

import java.util.Random;

/** Where the three stations of an Orbital Habitat stand on their orbit: always the same for a planet, and never evenly. */
public final class HabitatAngles {
    private HabitatAngles() {}

    /** The least angle between two stations: they do not overlap, also around a world with a radius of 25. */
    static final float LEAST = 45f;
    /** The widest of the three gaps has at least this angle. */
    static final float WIDEST = 160f;
    /** All three go around at the same speed, so the gaps change only by rounding: far less than this in 20 years. */
    private static final float ROUNDING = 5f;

    /** One angle for each station, in degrees. */
    public static float[] of(String planet) {
        // The ids of two moons can differ in one digit, and Random gives neighboring seeds almost the same first numbers.
        long seed = planet.hashCode() * 0x9e3779b97f4a7c15L;
        Random random = new Random(seed ^ seed >>> 32);
        float a, b, c;
        do {
            a = LEAST + random.nextFloat() * (360f - 3f * LEAST);
            b = LEAST + random.nextFloat() * (360f - 3f * LEAST);
            c = 360f - a - b;
        } while (c < LEAST || Math.max(a, Math.max(b, c)) < WIDEST);
        float first = random.nextFloat() * 360f;
        float second = (first + a) % 360f, third = (first + a + b) % 360f;
        return random.nextBoolean() ? new float[]{first, second, third} : new float[]{first, third, second};
    }

    /** The stations have these gaps between them, wherever they are on their way around. */
    public static boolean fit(float[] now, float[] angles) {
        for (int i = 1; i < angles.length; i++) {
            float off = Math.abs(now[i] - now[0] - angles[i] + angles[0]) % 360f;
            if (Math.min(off, 360f - off) > ROUNDING) return false;
        }
        return true;
    }
}
