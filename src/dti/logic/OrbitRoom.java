package dti.logic;

import java.util.List;

/** Finds a free place on an orbit for shades, mirrors and Captive Suns. */
public final class OrbitRoom {
    private OrbitRoom() {}

    /**
     * How far to turn a row as a whole, in degrees to either side: the least at which nothing in it touches one of the others.
     * 0 when the row is free where it is, and also when there is no room at all.
     *
     * @param angles the row, on one orbit of this radius, each as big as size (a radius too)
     * @param others the angle, the orbit's radius and the size of each
     */
    public static int turn(float[] angles, float radius, float size, List<float[]> others) {
        for (int i = 0; i <= 180; i++) {
            if (free(angles, i, radius, size, others)) return i;
            if (free(angles, -i, radius, size, others)) return -i;
        }
        return 0;
    }

    private static boolean free(float[] angles, int turn, float radius, float size, List<float[]> others) {
        for (float a : angles) {
            for (float[] o : others) {
                double between = Math.toRadians(a + turn - o[0]);
                if (Math.hypot(radius - o[1] * Math.cos(between), o[1] * Math.sin(between)) < size + o[2]) return false;
            }
        }
        return true;
    }
}
