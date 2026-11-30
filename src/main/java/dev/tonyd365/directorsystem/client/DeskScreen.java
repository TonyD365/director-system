package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.DeskNet;
import dev.tonyd365.directorsystem.Tally;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The director desk: a multiview with the preview (green) and program (orange) pictures and the eight inputs, the two
 * buses with one button per input, and CUT / AUTO / FTB. Keys: 1-8 preview, Shift+1-8 program, Space cut, Enter auto.
 */
public class DeskScreen extends Screen {
    static final int ORANGE = 0xFFFF8A1F, GREEN = 0xFF2EE86A, DARK = 0xFF1B1D22, PANEL = 0xFF2A2C33, BTN = 0xFF40434C;
    private static final int W = 330, H = 224;
    private final BlockPos pos;

    private record Btn(int x, int y, int w, int h, int action, int arg, String label) { }

    public DeskScreen(BlockPos pos) {
        super(Component.translatable("block.directorsystem.director_desk"));
        this.pos = pos;
    }

    private DeskBlockEntity desk() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof DeskBlockEntity d ? d : null;
    }

    private List<Btn> buttons() {
        List<Btn> list = new ArrayList<>();
        int x0 = (width - W) / 2, y0 = (height - H) / 2;
        for (int i = 0; i <= DeskBlockEntity.SLOTS; i++) {
            int arg = i == DeskBlockEntity.SLOTS ? -1 : i;
            String label = i == DeskBlockEntity.SLOTS ? "BLK" : String.valueOf(i + 1);
            list.add(new Btn(x0 + 36 + i * 27, y0 + 138, 24, 16, DeskNet.SET_PGM, arg, label));
            list.add(new Btn(x0 + 36 + i * 27, y0 + 160, 24, 16, DeskNet.SET_PVW, arg, label));
        }
        list.add(new Btn(x0 + 36, y0 + 184, 60, 18, DeskNet.CUT, 0, "CUT"));
        list.add(new Btn(x0 + 100, y0 + 184, 60, 18, DeskNet.AUTO, 0, "AUTO"));
        list.add(new Btn(x0 + 164, y0 + 184, 76, 18, DeskNet.FTB, 0, "FTB"));
        return list;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        DeskBlockEntity d = desk();
        if (d == null) {
            onClose();
            return;
        }
        int x0 = (width - W) / 2, y0 = (height - H) / 2;
        g.fill(x0 - 4, y0 - 4, x0 + W + 4, y0 + H + 4, 0xFF0C0D10);
        g.fill(x0, y0, x0 + W, y0 + H, DARK);
        pane(g, d, d.pvw, x0 + 8, y0 + 8, 150, 80, "PVW", GREEN, d.pvw >= 0 ? GREEN : 0);
        int pgmShown = d.pgm;
        pane(g, d, pgmShown, x0 + 172, y0 + 8, 150, 80, "PGM", ORANGE, pgmShown >= 0 || d.mix > 0 ? ORANGE : 0);
        for (int i = 0; i < DeskBlockEntity.SLOTS; i++) {
            int tx = x0 + 8 + i * 40, ty = y0 + 96;
            Tally t = d.tallyOf(i);
            int frame = t == Tally.PGM ? ORANGE : t == Tally.PVW ? GREEN : 0xFF30333B;
            g.fill(tx - 2, ty - 2, tx + 36, ty + 22, frame);
            g.fill(tx, ty, tx + 34, ty + 20, d.status[i] == DeskBlockEntity.OK ? 0xFF1A2A5E : 0xFF0B0E18);
            if (d.status[i] == DeskBlockEntity.OK) {
                figure(g, tx + 17, ty + 20, 1);
            } else {
                g.drawCenteredString(font, d.status[i] == DeskBlockEntity.NONE ? "-" : "?", tx + 17, ty + 6, 0xFF666A75);
            }
            g.drawCenteredString(font, "CAM " + (i + 1), tx + 17, ty + 25, t == Tally.OFF ? 0xFFB0B4C0 : frame);
        }
        g.drawString(font, "PGM", x0 + 8, y0 + 142, ORANGE, false);
        g.drawString(font, "PVW", x0 + 8, y0 + 164, GREEN, false);
        for (Btn b : buttons()) {
            boolean hover = mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h;
            int bg = hover ? 0xFF565A66 : BTN, fg = 0xFFE6E8EE;
            if (b.action == DeskNet.SET_PGM && lit(d.pgm, b.arg, d.mix)) {
                bg = ORANGE;
                fg = 0xFF111111;
            } else if (b.action == DeskNet.SET_PVW && d.pvw == b.arg) {
                bg = GREEN;
                fg = 0xFF111111;
            } else if (b.action == DeskNet.AUTO && d.mix > 0) {
                bg = ORANGE;
                fg = 0xFF111111;
            } else if (b.action == DeskNet.FTB) {
                bg = d.pgm == -1 ? 0xFFD04040 : hover ? 0xFF8A3535 : 0xFF6A2626;
            }
            g.fill(b.x, b.y, b.x + b.w, b.y + b.h, bg);
            g.drawString(font, b.label, b.x + (b.w - font.width(b.label)) / 2, b.y + (b.h - 8) / 2, fg, false);
        }
        g.drawString(font, "1-8 PVW  Shift+1-8 PGM  Space CUT  Enter AUTO", x0 + 36, y0 + 208, 0xFF8A8E9A, false);
        super.render(g, mx, my, partial);
    }

    private static boolean lit(int pgm, int arg, int mix) {
        return pgm == arg;
    }

    private void pane(GuiGraphics g, DeskBlockEntity d, int slot, int x, int y, int w, int h, String bus, int colour, int frame) {
        g.fill(x - 3, y - 3, x + w + 3, y + h + 3, frame == 0 ? 0xFF30333B : frame);
        boolean live = slot >= 0 && slot < DeskBlockEntity.SLOTS && d.status[slot] == DeskBlockEntity.OK;
        g.fill(x, y, x + w, y + h, live ? 0xFF1A2A5E : 0xFF0B0E18);
        if (live) {
            figure(g, x + w / 2, y + h, 3);
        } else {
            g.drawCenteredString(font, slot < 0 ? "BLACK" : "NO SIGNAL", x + w / 2, y + h / 2 - 4, 0xFF666A75);
        }
        String text = bus + (slot >= 0 ? " CAM " + (slot + 1) : "");
        g.fill(x + w / 2 - 38, y + h - 14, x + w / 2 + 38, y + h - 2, 0xCC000000);
        g.drawCenteredString(font, text, x + w / 2, y + h - 12, colour);
    }

    /** A stand-in picture (a person in a spotlight); the live camera image is not drawn yet. */
    private static void figure(GuiGraphics g, int cx, int bottom, int s) {
        g.fill(cx - 6 * s, bottom - 5 * s, cx + 6 * s, bottom, 0xFF4A3426);
        g.fill(cx - 2 * s, bottom - 11 * s, cx + 2 * s, bottom - 5 * s, 0xFFA8344A);
        g.fill(cx - s * 3 / 2, bottom - 15 * s, cx + s * 3 / 2, bottom - 11 * s, 0xFFE0A07A);
    }

    private void send(int action, int arg) {
        var buf = PacketByteBufs.create();
        DeskNet.write(buf, pos, action, arg);
        ClientPlayNetworking.send(DeskNet.ACTION, buf);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (Btn b : buttons()) {
            if (mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h) {
                send(b.action, b.arg);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_8) {
            send((mods & GLFW.GLFW_MOD_SHIFT) != 0 ? DeskNet.SET_PGM : DeskNet.SET_PVW, key - GLFW.GLFW_KEY_1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_SPACE) {
            send(DeskNet.CUT, 0);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            send(DeskNet.AUTO, 0);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
