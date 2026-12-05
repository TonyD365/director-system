package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.Panel;

import java.util.function.ToIntFunction;

/** Draws the solid parts of a console panel: module plates, key caps with their letters, fader slots, joystick base, displays. */
final class ConsoleGfx {
    static final int ORANGE = 0xFF8A1F, GREEN = 0x2EE86A, RED = 0xD04040, BLUE = 0x4682BE;
    static final int KEY_Y = 10;
    static final double PLATE_H = 0.5, KEY_H = 1.5, PRESSED_H = 1.0;

    private ConsoleGfx() {
    }

    static int cap(String style) {
        return switch (style) {
            case "pgm" -> 0x4A3426;
            case "pvw" -> 0x264434;
            case "ftb" -> 0x6E2828;
            case "on" -> 0x2E3036;
            case "col" -> 0x3C3C42;
            case "text" -> 0x141519;
            case "sel" -> 0x30384E;
            case "preset" -> 0x3A3E4E;
            case "store" -> 0x786024;
            case "src" -> 0x343846;
            default -> 0x40434C;
        };
    }

    static int ink(String style) {
        return switch (style) {
            case "pgm" -> 0xFFFFC896;
            case "pvw" -> 0xFFAAFFC8;
            case "text" -> 0xFF8C909A;
            case "sel", "preset" -> 0xFFDCE4FF;
            default -> 0xFFEBEBF0;
        };
    }

    /**
     * @param lit the colour (rgb) a control is lit in, or -1 when it is not lit; lit keys are drawn lower, as if pressed
     */
    static void base(PanelDraw g, Panel panel, ToIntFunction<Panel.Control> lit) {
        base(g, panel, lit, Panel.Control::text, 0);
    }

    /** As above, with the text on each key given by {@code label} (the numbers on the keys change with the SHIFT page). */
    static void base(PanelDraw g, Panel panel, ToIntFunction<Panel.Control> lit, java.util.function.Function<Panel.Control, String> label, int page) {
        for (Panel.Plate p : panel.plates()) {
            if (p.page() >= 0 && p.page() != page) {
                continue;
            }
            g.box(p.x(), p.y(), p.w(), p.h(), KEY_Y, PLATE_H, 0x2D3039);
            g.box(p.x(), p.y(), p.w(), 1.5, KEY_Y + PLATE_H, 0.25, 0x555965);
            if (!p.title().isEmpty()) {
                g.text(p.title(), p.x() + 6, p.y() + 5, KEY_Y + PLATE_H + 0.25, 0.8, 0xFF9AA0AE);
            }
        }
        for (Panel.Label l : panel.labels()) {
            if (l.page() >= 0 && l.page() != page) {
                continue;
            }
            double s = Math.min(1.0, (l.w() - 2) / Math.max(1, PanelDraw.width(l.text(), 1)));
            g.text(l.text(), l.x() + (l.w() - PanelDraw.width(l.text(), s)) / 2, l.y() + (l.h() - 9 * s) / 2, KEY_Y + PLATE_H, s, 0xFFB0B6C4);
        }
        for (Panel.Control c : panel.controls()) {
            if (!c.on(page)) {
                continue;
            }
            switch (c.kind()) {
                case "button", "text" -> {
                    int on = lit.applyAsInt(c);
                    int rgb = on >= 0 ? on : cap(c.style());
                    double h = on >= 0 ? PRESSED_H : KEY_H;
                    g.box(c.x(), c.y(), c.w(), c.h(), KEY_Y + PLATE_H, h, rgb);
                    String text = label.apply(c);
                    if (!text.isEmpty()) {
                        double s = Math.min(1.15, (c.w() - 4) / Math.max(1, PanelDraw.width(text, 1)));
                        int ink = on >= 0 && !c.style().equals("col") ? 0xFF101010 : ink(c.style());
                        g.textCentered(text, c.x(), c.x() + c.w(), c.y() + (c.h() - 9 * s) / 2, KEY_Y + PLATE_H + h, s, ink);
                    }
                }
                case "fader" -> {
                    g.box(c.x() - 2, c.y() - 2, c.w() + 4, c.h() + 4, KEY_Y + PLATE_H, 0.2, 0x5A5D68);
                    g.box(c.x() + c.w() / 2 - 2, c.y(), 4, c.h(), KEY_Y + PLATE_H, 0.35, 0x050608);
                    for (int i = 0; i <= 10; i++) {
                        g.box(c.x() - 7, c.y() + (c.h() - 1) * i / 10.0, 4, 1, KEY_Y + PLATE_H, 0.2, 0x8A8E9A);
                    }
                }
                case "stick" -> {
                    double cx = c.x() + c.w() / 2, cy = c.y() + c.h() / 2;
                    double s = size(c);
                    g.box(cx - 36 * s, cy - 24 * s, 72 * s, 48 * s, KEY_Y + PLATE_H, 1.0, 0x4A4D58);
                    g.box(cx - 24 * s, cy - 36 * s, 48 * s, 72 * s, KEY_Y + PLATE_H, 1.0, 0x4A4D58);
                    g.box(cx - 30 * s, cy - 30 * s, 60 * s, 60 * s, KEY_Y + PLATE_H, 0.7, 0x3A3D47);
                    g.box(cx - 18 * s, cy - 18 * s, 36 * s, 36 * s, KEY_Y + PLATE_H + 1.0, 0.6, 0x15161A);
                }
                default -> { }
            }
        }
        for (Panel.Extra e : panel.extras()) {
            g.box(e.x() - 2, e.y() - 2, e.w() + 4, e.h() + 4, KEY_Y + PLATE_H, 0.5, 0x15161A);
            g.box(e.x(), e.y(), e.w(), e.h(), KEY_Y + PLATE_H, 0.7, 0x020305);
        }
    }

    /** A fader knob sliding along the control's track (value 1 = top). */
    static void handle(PanelDraw g, Panel.Control k, float value, double depth, double height) {
        double v0 = k.y() + (1 - value) * (k.h() - depth);
        g.box(k.x() - 5, v0, k.w() + 10, depth, KEY_Y + PLATE_H + 0.3, height, 0xDCDFE6);
        g.box(k.x() - 5, v0 + depth / 2 - 1, k.w() + 10, 2, KEY_Y + PLATE_H + 0.3 + height, 0.1, 0xE8872B);
    }

    /** The joystick drawn to fit its control (full size at 72 panel pixels). */
    private static double size(Panel.Control k) {
        return Math.min(1, Math.min(k.w(), k.h()) / 72);
    }

    /** The joystick: a post and a knob leaning towards (dx, dy) panel pixels from the base centre. */
    static void stick(PanelDraw g, Panel.Control k, double dx, double dy) {
        double cx = k.x() + k.w() / 2, cy = k.y() + k.h() / 2, s = size(k);
        double base = KEY_Y + PLATE_H + 1.6 * s, tall = s * s;   // a small stick is a low one: it must not hide the keys behind it
        dx *= s;
        dy *= s;
        g.post(cx, cy, base, 9 * s, cx + dx, cy + dy, base + 5 * tall, 9 * s, 0x464952);
        g.box(cx + dx - 9 * s, cy + dy - 9 * s, 18 * s, 18 * s, base + 5 * tall, 3.5 * tall, 0x3A3D46);
        g.box(cx + dx - 4 * s, cy + dy - 4 * s, 8 * s, 8 * s, base + 8.5 * tall, 0.25, 0xE8872B);
    }
}
