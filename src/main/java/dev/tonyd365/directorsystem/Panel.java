package dev.tonyd365.directorsystem;

import com.google.gson.Gson;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.io.InputStreamReader;
import java.util.List;

/**
 * The layout of the director desk's top panel, read from {@code assets/directorsystem/panel.json} (written by
 * scripts/gen_assets.py together with the baked panel texture, so the picture and the clickable areas cannot drift).
 * Panel coordinates are texture pixels: 384 x 256, 128 per block; u grows to the operator's right, v towards the operator.
 */
public final class Panel {
    public record Control(String id, String kind, double x, double y, double w, double h, String hint) {
        public boolean contains(double u, double v) {
            return u >= x && u < x + w && v >= y && v < y + h;
        }
    }

    private record File(int width, int height, List<Control> controls) {
    }

    public static final int PX = 128;
    public static final List<Control> CONTROLS;

    static {
        File f = new Gson().fromJson(new InputStreamReader(Panel.class.getResourceAsStream("/assets/directorsystem/panel.json")), File.class);
        CONTROLS = f.controls();
    }

    private Panel() {
    }

    public record Pt(double u, double v) {
    }

    /** Hit position on the top of a console whose main (back, middle) block is {@code main}, as panel coordinates. */
    public static Pt local(BlockPos main, Direction facing, Vec3 hit) {
        Direction right = facing.getCounterClockWise();
        double dx = hit.x - (main.getX() + 0.5), dy = hit.y - (main.getY() + 0.5), dz = hit.z - (main.getZ() + 0.5);
        double along = dx * right.getStepX() + dz * right.getStepZ();
        double deep = dx * facing.getStepX() + dz * facing.getStepZ();
        return new Pt((along + 1.5) * PX, (deep + 0.5) * PX);
    }

    public static Control at(double u, double v) {
        for (Control c : CONTROLS) {
            if (c.contains(u, v)) {
                return c;
            }
        }
        return null;
    }

    public static Control byId(String id) {
        for (Control c : CONTROLS) {
            if (c.id().equals(id)) {
                return c;
            }
        }
        return null;
    }
}
