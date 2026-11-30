package dev.tonyd365.directorsystem;

/** What each control of the desk panel does. Used by right-clicks and mouse-wheel turns (server side) and by the hover readout (client). */
public final class DeskControls {
    private DeskControls() {
    }

    private static double along(Panel.Control c, Panel.Pt p) {
        return Math.max(0, Math.min(1, 1 - (p.v() - c.y()) / c.h()));
    }

    /** A right-click on a control. Returns false when it needs the client (text boxes). */
    public static boolean press(DeskBlockEntity d, Panel.Control c, Panel.Pt p) {
        String[] id = c.id().split("\\.");
        switch (id[0]) {
            case "pgm" -> d.setPgm(Integer.parseInt(id[1]) == 16 ? -1 : Integer.parseInt(id[1]));
            case "pvw" -> d.setPvw(Integer.parseInt(id[1]) == 16 ? -1 : Integer.parseInt(id[1]));
            case "cut" -> d.cut();
            case "auto" -> d.auto();
            case "ftb" -> d.fadeToBlack();
            case "tbar" -> d.setTbar((float) along(c, p));
            case "gfx" -> {
                if (id[1].equals("toggle")) {
                    d.toggleGfx(Integer.parseInt(id[2]));
                } else if (id[1].equals("color")) {
                    d.cycleColor(Integer.parseInt(id[2]));
                } else {
                    return false;
                }
            }
            case "ptz" -> {
                switch (id[1]) {
                    case "prev" -> d.selectCamera(-1);
                    case "next" -> d.selectCamera(1);
                    case "home" -> d.ptzHome();
                    case "zoom" -> d.ptz(0, 0, (float) along(c, p));
                    case "stick" -> { } // the joystick works while held: see hold()
                    default -> { }
                }
            }
            default -> { }
        }
        return true;
    }

    /**
     * Called every tick while the right mouse button is held on a control: the joystick pans and tilts towards the side
     * you point at (up to 6 degrees per tick), faders follow the crosshair like a dragged knob.
     */
    public static void hold(DeskBlockEntity d, Panel.Control c, Panel.Pt p) {
        switch (c.id()) {
            case "ptz.stick" -> {
                double dx = (p.u() - (c.x() + c.w() / 2)) / (c.w() / 2), dy = (p.v() - (c.y() + c.h() / 2)) / (c.h() / 2);
                if (Math.abs(dx) > 0.08 || Math.abs(dy) > 0.08) {
                    d.ptzNudge((float) (dx * 6), (float) (-dy * 4));
                }
            }
            case "ptz.zoom", "tbar" -> press(d, c, p);
            default -> { }
        }
    }

    public static boolean holdable(Panel.Control c) {
        return c.id().equals("ptz.stick") || c.id().equals("ptz.zoom") || c.id().equals("tbar");
    }

    /** One notch of the mouse wheel over a control (dir +1 or -1). Returns whether the control reacts to it. */
    public static boolean scroll(DeskBlockEntity d, Panel.Control c, int dir) {
        switch (c.id()) {
            case "tbar" -> d.setTbar(Math.max(0, Math.min(1, d.tbar + dir * 0.1F)));
            case "ptz.zoom", "ptz.stick" -> d.ptzZoomBy(dir * 0.05F);
            default -> {
                return false;
            }
        }
        return true;
    }

    public static boolean scrollable(Panel.Control c) {
        return c.id().equals("tbar") || c.id().equals("ptz.zoom") || c.id().equals("ptz.stick");
    }

    /** The text shown when pointing at a control. */
    public static String readout(DeskBlockEntity d, Panel.Control c) {
        String[] id = c.id().split("\\.");
        String extra = switch (id[0]) {
            case "pgm" -> "now " + (d.pgm < 0 ? "black" : "camera " + (d.pgm + 1));
            case "pvw" -> "now " + (d.pvw < 0 ? "nothing" : "camera " + (d.pvw + 1));
            case "tbar" -> Math.round(d.tbar * 100) + "%";
            case "gfx" -> id[1].equals("text") ? "\"" + d.text[Integer.parseInt(id[2])] + "\"" : id[1].equals("toggle") ? (d.gfxOn[Integer.parseInt(id[2])] ? "on air" : "off") : "";
            case "ptz" -> {
                int s = d.ctrlSel;
                yield "camera " + (s + 1) + ": pan " + Math.round(d.pan[s]) + ", tilt " + Math.round(d.tilt[s]) + ", zoom " + Math.round(d.zoom[s] * 100) + "%";
            }
            default -> "";
        };
        return extra.isEmpty() ? c.hint() : c.hint() + "  [" + extra + "]";
    }
}
