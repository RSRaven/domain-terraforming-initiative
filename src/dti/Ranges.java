package dti;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.econ.impl.ItemEffectsRepo;
import com.fs.starfarer.api.impl.campaign.intel.misc.HypershuntIntel;
import com.fs.starfarer.api.util.Misc;
import dti.ui.Ui;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Vector2f;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * How far each hypershunt reaches that the player knows and that works, whoever built it, and the systems with a working
 * AoTD receiver. {@link RangesTerrain} and {@link RangesButton} draw it on the sector map.
 */
final class Ranges {
    /** The LunaLib setting: no circles and no button when it is off. */
    static final String SETTING = "dti_hypershuntRanges";
    /** Set in the sector memory while the button on the map is off. */
    static final String HIDDEN = "$dti_hypershuntRangesHidden";

    static final class Circle {
        /** The center in hyperspace, and the reach in light-years. */
        final float x, y, lightYears;

        Circle(Vector2f center, float lightYears) {
            x = center.x;
            y = center.y;
            this.lightYears = lightYears;
        }
    }

    final List<Circle> circles = new ArrayList<>();
    /** The systems with a working receiver. */
    final List<Vector2f> receivers = new ArrayList<>();

    /** Reads the game now. With AoTD only a claimed hypershunt with a restored Collector works, and AoTD sets its reach. */
    static Ranges read() {
        Ranges out = new Ranges();
        if (Unlocks.aotd()) {
            AotdHypershunts.read(out);
            return out;
        }
        // The two things the game asks of a hypershunt before a Hypershunt Tap can use it.
        for (IntelInfoPlugin i : Global.getSector().getIntelManager().getIntel(HypershuntIntel.class)) {
            SectorEntityToken e = ((HypershuntIntel) i).getEntity();
            if (e != null && e.getMemoryWithoutUpdate().contains("$usable")) out.add(e, ItemEffectsRepo.CORONAL_TAP_LIGHT_YEARS);
        }
        return out;
    }

    void add(SectorEntityToken hypershunt, float lightYears) {
        circles.add(new Circle(hypershunt.getLocationInHyperspace(), lightYears));
    }

    // ---- shown or hidden ----

    static boolean shown() {
        return DtiSettings.on(SETTING) && !hidden();
    }

    static boolean hidden() {
        return Global.getSector().getMemoryWithoutUpdate().getBoolean(HIDDEN);
    }

    static void hide(boolean hide) {
        MemoryAPI memory = Global.getSector().getMemoryWithoutUpdate();
        if (hide) memory.set(HIDDEN, true);
        else memory.unset(HIDDEN);
    }

    // ---- drawing ----

    private static final Color COLOR = new Color(110, 170, 255);
    private static final int SIDES = 96;
    private static Ranges last;
    private static long readAt;

    /** What the map shows, read again after a second: the map draws every frame. */
    private static Ranges now() {
        long time = System.currentTimeMillis();
        if (last == null || time - readAt > 1000L || time < readAt) {
            last = read();
            readAt = time;
        }
        return last;
    }

    /** Another game was loaded. */
    static void forget() {
        last = null;
    }

    /** Draws on a map whose hyperspace center is at cx, cy, with this many screen units for one world unit. Nothing while hidden. */
    static void draw(float cx, float cy, float factor, float alphaMult) {
        if (!shown()) return;
        Ranges r = now();
        if (r.circles.isEmpty() && r.receivers.isEmpty()) return;
        float ly = Misc.getUnitsPerLightYear() * factor;
        Ui.begin();
        for (Circle c : r.circles) {
            float x = cx + c.x * factor, y = cy + c.y * factor, radius = c.lightYears * ly;
            ring(x, y, 0f, radius, 0.05f * alphaMult);
            ring(x, y, radius - 2f, radius, 0.6f * alphaMult);
        }
        for (Vector2f s : r.receivers) ring(cx + s.x * factor, cy + s.y * factor, 9f, 12f, 0.9f * alphaMult);
        Ui.end();
    }

    private static void ring(float x, float y, float inner, float outer, float alpha) {
        GL11.glColor4ub((byte) COLOR.getRed(), (byte) COLOR.getGreen(), (byte) COLOR.getBlue(), (byte) (255f * alpha));
        GL11.glBegin(GL11.GL_QUADS);
        for (int i = 0; i < SIDES; i++) {
            double a = 2 * Math.PI * i / SIDES, b = 2 * Math.PI * (i + 1) / SIDES;
            float ax = (float) Math.cos(a), ay = (float) Math.sin(a), bx = (float) Math.cos(b), by = (float) Math.sin(b);
            GL11.glVertex2f(x + ax * inner, y + ay * inner);
            GL11.glVertex2f(x + ax * outer, y + ay * outer);
            GL11.glVertex2f(x + bx * outer, y + by * outer);
            GL11.glVertex2f(x + bx * inner, y + by * inner);
        }
        GL11.glEnd();
    }
}
