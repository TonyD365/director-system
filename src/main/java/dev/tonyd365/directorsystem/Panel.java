package dev.tonyd365.directorsystem;

import com.google.gson.Gson;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.io.InputStreamReader;
import java.util.List;

/**
 * The layout of a console's top surface, read from {@code assets/directorsystem/panel_<name>.json} (written by
 * scripts/gen_assets.py together with the models, so the geometry and the clickable areas cannot drift apart).
 * Panel coordinates are pixels, 128 per block: u grows to the operator's right, v towards the operator.
 * A console is {@code cols} blocks wide and {@code rows} deep; its main block is in the back row at column {@code mainCol}.
 */
public final class Panel {
    public record Control(String id, String kind, double x, double y, double w, double h, String hint, String text, String style, int page) {
        /** Whether this control is on the panel while page {@code p} shows (-1: on every page). */
        public boolean on(int p) {
            return page < 0 || page == p;
        }

        public boolean contains(double u, double v) {
            return u >= x && u < x + w && v >= y && v < y + h;
        }
    }

    public record Extra(String kind, double x, double y, double w, double h) {
    }

    /** A raised module plate that groups controls, with its title. */
    public record Plate(double x, double y, double w, double h, String title, int page) {
    }

    /** A printed label on the deck. */
    public record Label(double x, double y, double w, double h, String text, String style, int page) {
    }

    private record File(int width, int height, List<Control> controls, List<Plate> plates, List<Label> labels, List<Extra> extras) {
    }

    public static final int PX = 128;
    public static final Panel DESK = new Panel("desk", 5, 2, 2, true);
    public static final Panel CCU = new Panel("ccu", 4, 2, 1, false);

    public final String name;
    public final int cols, rows, mainCol;
    /** The back row carries a tall monitor (the desk). */
    public final boolean tall;
    public final List<Control> controls;
    public final List<Extra> extras;
    public final List<Plate> plates;
    public final List<Label> labels;

    public List<Control> controls() {
        return controls;
    }

    public List<Extra> extras() {
        return extras;
    }

    public List<Plate> plates() {
        return plates;
    }

    public List<Label> labels() {
        return labels;
    }

    private Panel(String name, int cols, int rows, int mainCol, boolean tall) {
        this.name = name;
        this.cols = cols;
        this.rows = rows;
        this.mainCol = mainCol;
        this.tall = tall;
        File f = new Gson().fromJson(new InputStreamReader(Panel.class.getResourceAsStream("/assets/minecraft_live_director_system/panel_" + name + ".json")), File.class);
        controls = f.controls();
        extras = f.extras();
        plates = f.plates();
        labels = f.labels();
    }

    public int parts() {
        return cols * rows;
    }

    /** Position of part {@code part} (column + cols * row) of a console whose main block is {@code main}. */
    public BlockPos partPos(BlockPos main, Direction facing, int part) {
        return main.relative(facing.getCounterClockWise(), part % cols - mainCol).relative(facing, part / cols);
    }

    /** The main block's position, from the position of one of the other parts. */
    public BlockPos mainPos(BlockPos pos, Direction facing, int part) {
        return pos.relative(facing.getClockWise(), part % cols - mainCol).relative(facing.getOpposite(), part / cols);
    }

    public record Pt(double u, double v) {
    }

    /** Hit position on the top of the console as panel coordinates. */
    public Pt local(BlockPos main, Direction facing, Vec3 hit) {
        Direction right = facing.getCounterClockWise();
        double dx = hit.x - (main.getX() + 0.5), dz = hit.z - (main.getZ() + 0.5);
        double along = dx * right.getStepX() + dz * right.getStepZ();
        double deep = dx * facing.getStepX() + dz * facing.getStepZ();
        return new Pt((along + mainCol + 0.5) * PX, (deep + 0.5) * PX);
    }

    /** The control at these panel coordinates, on the page that shows. */
    public Control at(double u, double v, int page) {
        for (Control c : controls) {
            if (c.on(page) && c.contains(u, v)) {
                return c;
            }
        }
        return null;
    }

    public Control byId(String id) {
        for (Control c : controls) {
            if (c.id().equals(id)) {
                return c;
            }
        }
        return null;
    }
}
