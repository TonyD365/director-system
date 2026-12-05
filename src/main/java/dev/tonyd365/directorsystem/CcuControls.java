package dev.tonyd365.directorsystem;

/** What the controls of the camera control unit do. They act on the camera selected on the unit, stored in its desk. */
public final class CcuControls {
    private CcuControls() {
    }

    private static double along(Panel.Control c, Panel.Pt p) {
        return Math.max(0, Math.min(1, 1 - (p.v() - c.y()) / c.h()));
    }

    public static void press(CcuBlockEntity u, Panel.Control c, Panel.Pt p) {
        DeskBlockEntity d = u.desk();
        if (d == null) {
            return;
        }
        String[] id = c.id().split("\\.");
        int s = d.ctrlSel;
        switch (id[0]) {
            case "nudge" -> {
                switch (id[1]) {
                    case "left" -> d.rig(s, d.pan[s] - 1, Float.NaN, Float.NaN, Float.NaN);
                    case "right" -> d.rig(s, d.pan[s] + 1, Float.NaN, Float.NaN, Float.NaN);
                    case "up" -> d.rig(s, Float.NaN, d.tilt[s] + 1, Float.NaN, Float.NaN);
                    default -> d.rig(s, Float.NaN, d.tilt[s] - 1, Float.NaN, Float.NaN);
                }
            }
            case "sel" -> {
                if (id[1].equals("shift")) {
                    d.toggleCtrlPage();
                } else {
                    d.ctrlSel = d.ctrlPage * DeskBlockEntity.KEYS + Integer.parseInt(id[1]);
                    d.rig(s, Float.NaN, Float.NaN, Float.NaN, Float.NaN);
                }
            }
            case "speed" -> {
                d.speed = Integer.parseInt(id[1]);
                d.rig(s, Float.NaN, Float.NaN, Float.NaN, Float.NaN);
            }
            case "preset" -> {
                int k = Integer.parseInt(id[1]);
                if (d.storeArmed) {
                    d.storePreset(s, k);
                } else {
                    d.recall(s, k);
                }
            }
            case "store" -> {
                d.storeArmed = !d.storeArmed;
                d.rig(s, Float.NaN, Float.NaN, Float.NaN, Float.NaN);
            }
            case "home" -> d.home(s);
            case "mic" -> {
                switch (id[1]) {
                    case "builtin" -> d.setMic(s, !d.micOn[s], null, Float.NaN);
                    case "ext" -> d.setMic(s, null, !d.extOn[s], Float.NaN);
                    default -> d.setMic(s, null, null, (float) along(c, p));
                }
            }
            case "zoom" -> d.rig(s, Float.NaN, Float.NaN, (float) along(c, p), Float.NaN);
            case "track" -> {
                if (!d.isCrane(s)) {
                    d.rig(s, Float.NaN, Float.NaN, Float.NaN, (float) along(c, p));
                }
            }
            default -> { }
        }
    }

    /** Held on the joystick: it deflects to the point you aim at (and springs back to the centre when let go), and the camera pans and tilts towards that side, up to 6 and 4 degrees per tick. Faders follow the crosshair. */
    public static void hold(CcuBlockEntity u, Panel.Control c, Panel.Pt p) {
        DeskBlockEntity d = u.desk();
        if (d == null) {
            return;
        }
        int s = d.ctrlSel;
        switch (c.id()) {
            case "stick" -> {
                double dx = Math.max(-1, Math.min(1, (p.u() - (c.x() + c.w() / 2)) / (c.w() / 2))), dy = Math.max(-1, Math.min(1, (p.v() - (c.y() + c.h() / 2)) / (c.h() / 2)));
                u.stickX = (float) dx;
                u.stickY = (float) dy;
                u.stickTime = u.getLevel().getGameTime();
                u.setChanged();
                u.getLevel().sendBlockUpdated(u.getBlockPos(), u.getBlockState(), u.getBlockState(), 3);
                if (Math.abs(dx) > 0.08 || Math.abs(dy) > 0.08) {
                    d.rig(s, d.pan[s] + (float) (dx * 6), d.tilt[s] + (float) (-dy * 4), Float.NaN, Float.NaN);
                }
            }
            case "zoom", "track", "mic.level" -> press(u, c, p);
            default -> { }
        }
    }

    public static boolean scroll(CcuBlockEntity u, Panel.Control c, int dir) {
        DeskBlockEntity d = u.desk();
        if (d == null) {
            return true;
        }
        int s = d.ctrlSel;
        switch (c.id()) {
            case "zoom", "stick" -> d.rig(s, Float.NaN, Float.NaN, d.zoom[s] + dir * 0.05F, Float.NaN);
            case "track" -> {
                if (!d.isCrane(s)) {
                    d.rig(s, Float.NaN, Float.NaN, Float.NaN, d.track[s] + dir * 0.05F);
                }
            }
            case "mic.level" -> d.setMic(s, null, null, d.micLevel[s] + dir * 0.1F);
            default -> {
                return false;
            }
        }
        return true;
    }

    public static String readout(CcuBlockEntity u, Panel.Control c) {
        DeskBlockEntity d = u.desk();
        if (d == null) {
            return c.hint() + "  [not linked: tune a Pairing Remote on a desk, then use it on this unit]";
        }
        int s = d.ctrlSel;
        String extra = switch (c.id().split("\\.")[0]) {
            case "sel" -> "now camera " + (s + 1);
            case "stick", "zoom", "track" -> "camera " + (s + 1) + ": pan " + Math.round(d.pan[s]) + ", tilt " + Math.round(d.tilt[s]) + ", zoom " + Math.round(d.zoom[s] * 100) + "%, track " + Math.round(d.track[s] * 100) + "%";
            case "preset" -> d.hasPreset[s][Integer.parseInt(c.id().substring(7))] ? "saved" : "empty";
            case "store" -> d.storeArmed ? "armed" : "off";
            case "mic" -> "camera " + (s + 1) + ": built-in " + (d.micOn[s] ? "on" : "off") + ", external " + (d.extOn[s] ? "on" : "off") + ", level " + Math.round(d.micLevel[s] * 100) + "%";
            case "speed" -> "now " + new String[] {"slow", "medium", "fast"}[d.speed];
            default -> "";
        };
        return extra.isEmpty() ? c.hint() : c.hint() + "  [" + extra + "]";
    }
}
