package dev.tonyd365.directorsystem;

/** What the controls of the director desk do. The desk switches pictures and sets graphics; it does not steer cameras (a camera control unit does). */
public final class DeskControls {
    private DeskControls() {
    }

    private static double along(Panel.Control c, Panel.Pt p) {
        return Math.max(0, Math.min(1, 1 - (p.v() - c.y()) / c.h()));
    }

    public static void press(DeskBlockEntity d, Panel.Control c, Panel.Pt p) {
        String[] id = c.id().split("\\.");
        switch (id[0]) {
            case "pgm" -> d.setPgm(d.slotOfKey(Integer.parseInt(id[1])));
            case "pvw" -> d.setPvw(d.slotOfKey(Integer.parseInt(id[1])));
            case "shift" -> d.togglePage();
            case "cut" -> d.cut();
            case "auto" -> d.auto();
            case "ftb" -> d.fadeToBlack();
            case "tbar" -> { }   // dragged by its handle (client/TBar): a click elsewhere on the slot does nothing
            case "rate" -> d.setMixLength(Integer.parseInt(id[1]));
            case "screen" -> d.setScreenSource(Integer.parseInt(id[1]));
            case "vol" -> d.setSpeakerLevel(d.speakerLevel + (id[1].equals("up") ? 0.1F : -0.1F));
            case "cue" -> {
                switch (id[1]) {
                    case "prev" -> d.selectCue(d.cueSel - 1);
                    case "next" -> d.selectCue(d.cueSel + 1);
                    case "store" -> d.storeCue();
                    case "go" -> d.goCue();
                    case "clear" -> d.clearGraphics();
                    default -> d.selectCue(Integer.parseInt(id[1]));
                }
            }
            case "gfx" -> {
                if (id[1].equals("page")) {
                    d.toggleGfxPage();
                } else if (id[1].equals("toggle")) {
                    d.toggleGfx(Integer.parseInt(id[2]));
                } else if (id[1].equals("color")) {
                    d.cycleColor(Integer.parseInt(id[2]));
                }
            }
            default -> { }
        }
    }

    public static void hold(DeskBlockEntity d, Panel.Control c, Panel.Pt p) {
    }

    public static boolean scroll(DeskBlockEntity d, Panel.Control c, int dir) {
        if (c.id().equals("tbar")) {
            d.notch(dir);
            return true;
        }
        return false;
    }

    public static String readout(DeskBlockEntity d, Panel.Control c) {
        String[] id = c.id().split("\\.");
        String extra = switch (id[0]) {
            case "shift" -> "keys show cameras " + (d.page * DeskBlockEntity.KEYS + 1) + " to " + (d.page * DeskBlockEntity.KEYS + DeskBlockEntity.KEYS);
            case "pgm" -> "now " + (d.pgm < 0 ? "black" : "camera " + (d.pgm + 1));
            case "pvw" -> "now " + (d.pvw < 0 ? "nothing" : "camera " + (d.pvw + 1));
            case "tbar" -> Math.round(d.tbar * 100) + "%";
            case "rate" -> "now " + d.mixLen / 20F + " s";
            case "vol" -> "now " + Math.round(d.speakerLevel * 100) + "%";
            case "screen" -> "now " + new String[] {"program", "preview camera", "all cameras"}[Math.max(0, Math.min(2, d.screenSrc))];
            case "gfx" -> id[1].equals("page") ? "showing: " + (d.gfxPage == 0 ? "graphics" : "cue list") : id[1].equals("text") ? "\"" + d.text[Integer.parseInt(id[2])] + "\"" : id[1].equals("toggle") ? (d.gfxOn[Integer.parseInt(id[2])] ? "on air" : "off") : "";
            case "cue" -> id[1].equals("go") ? "next: cue " + (d.cueSel + 1) : id[1].equals("store") || id[1].equals("prev") || id[1].equals("next") || id[1].equals("clear") ? "selected: cue " + (d.cueSel + 1)
                    : "\"" + String.join(" / ", d.cues[Integer.parseInt(id[1])]) + "\"";
            default -> "";
        };
        return extra.isEmpty() ? c.hint() : c.hint() + "  [" + extra + "]";
    }
}
