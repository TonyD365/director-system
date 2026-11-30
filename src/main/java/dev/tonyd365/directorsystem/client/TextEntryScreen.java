package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.DeskNet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** A small text box for the text of an on-air graphic (lower third, logo, title card, ticker). */
public class TextEntryScreen extends Screen {
    private static final String[] NAMES = {"Lower third: name", "Lower third: second line", "Logo text", "Title card text", "Ticker text"};
    private final BlockPos desk;
    private final int index;
    private EditBox box;

    public TextEntryScreen(BlockPos desk, int index) {
        super(Component.literal(NAMES[Math.min(index, 4)]));
        this.desk = desk;
        this.index = index;
    }

    @Override
    protected void init() {
        String current = minecraft.level.getBlockEntity(desk) instanceof DeskBlockEntity d ? d.text[index] : "";
        box = new EditBox(font, width / 2 - 150, height / 2 - 10, 300, 20, title);
        box.setMaxLength(120);
        box.setValue(current);
        addRenderableWidget(box);
        setInitialFocus(box);
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> done()).bounds(width / 2 - 40, height / 2 + 18, 80, 20).build());
    }

    private void done() {
        var buf = PacketByteBufs.create();
        buf.writeBlockPos(desk);
        buf.writeByte(index);
        buf.writeUtf(box.getValue(), 120);
        ClientPlayNetworking.send(DeskNet.TEXT, buf);
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 257 || key == 335) {
            done();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, height / 2 - 26, 0xFFFFFFFF);
        super.render(g, mx, my, partial);
    }
}
