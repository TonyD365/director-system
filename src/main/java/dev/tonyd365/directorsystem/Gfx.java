package dev.tonyd365.directorsystem;

/** The on-air graphics the desk can cut on and off, like a TV news station: lower third, logo bug, title card, ticker. */
public final class Gfx {
    public static final int LOWER = 0, LOGO = 1, TITLE = 2, TICKER = 3;
    public static final String[] NAMES = {"Lower third", "Logo", "Title card", "Ticker"};
    /** Text fields: 0 lower-third name, 1 lower-third line two, 2 logo, 3 title card, 4 ticker. */
    public static final int TEXTS = 5;
    public static final int[] PALETTE = {0xFFD7262B, 0xFF1F6FEB, 0xFFF0A800, 0xFF2EA043, 0xFF8957E5, 0xFFEDEDED};

    private Gfx() {
    }
}
