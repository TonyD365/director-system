package dev.tonyd365.directorsystem;

/** A console's block entity: what its panel controls do. The same calls serve right-clicks, held buttons and the mouse wheel. */
public interface ConsoleEntity {
    Panel panel();

    /** Which page of the panel shows (controls on other pages are not there). */
    default int panelPage() {
        return 0;
    }

    /** A right-click on a control (server side). */
    void press(Panel.Control c, Panel.Pt p);

    /** A right-click by this player. */
    default void press(Panel.Control c, Panel.Pt p, net.minecraft.world.entity.player.Player player) {
        press(c, p);
    }

    /** The right button is held on a control: called every tick. */
    default void hold(Panel.Control c, Panel.Pt p) {
    }

    /** One notch of the mouse wheel; returns whether the control reacts to it. */
    default boolean scroll(Panel.Control c, int dir) {
        return false;
    }

    boolean holdable(Panel.Control c);

    boolean scrollable(Panel.Control c);

    /** The text shown when pointing at a control (client). */
    String readout(Panel.Control c);
}
