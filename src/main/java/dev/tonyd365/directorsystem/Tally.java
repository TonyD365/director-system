package dev.tonyd365.directorsystem;

import net.minecraft.util.StringRepresentable;

/** The state of a camera's tally light: orange on program (PGM), green on preview (PVW), dark otherwise. */
public enum Tally implements StringRepresentable {
    OFF("off"), PVW("pvw"), PGM("pgm");

    private final String name;

    Tally(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    /**
     * The one rule of the mod. A camera that has no signal is dark. A camera on program is orange, and so is the camera
     * that is being mixed in while a mix runs (both pictures are on air then). Otherwise a camera on preview is green.
     */
    public static Tally of(boolean hasSignal, int slot, int pgm, int pvw, boolean mixing) {
        if (!hasSignal) {
            return OFF;
        }
        if (slot == pgm || (mixing && slot == pvw)) {
            return PGM;
        }
        return slot == pvw ? PVW : OFF;
    }
}
