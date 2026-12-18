package com.mentalfrostbyte.jello.cosmetics;

/** A plain block player in model space (the neck at the origin), for pictures of cosmetics as worn. */
final class PlayerFigure {
    static final int SKIN = 0xFFE2B48E;
    static final int HAIR = 0xFF4A3426;
    static final int SHIRT = 0xFF4F7FB8;
    static final int PANTS = 0xFF3A3F4C;
    static final int SHOE = 0xFF2A2C31;

    private PlayerFigure() {
    }

    static void draw(Mesh m) {
        // head and hair
        m.box(-4, -8, -4, 4, 0, 4, SKIN);
        m.box(-4.2F, -8.2F, -4.2F, 4.2F, -6.4F, 4.2F, HAIR);
        m.box(-4.2F, -8.2F, 2.6F, 4.2F, -2.0F, 4.2F, HAIR);
        // body, arms, legs
        m.box(-4, 0, -2, 4, 12, 2, SHIRT);
        m.box(-8, 0, -2, -4, 4, 2, SHIRT);
        m.box(-8, 4, -2, -4, 12, 2, SKIN);
        m.box(4, 0, -2, 8, 4, 2, SHIRT);
        m.box(4, 4, -2, 8, 12, 2, SKIN);
        m.box(-4, 12, -2, 0, 21, 2, PANTS);
        m.box(0, 12, -2, 4, 21, 2, PANTS);
        m.box(-4, 21, -2, 0, 24, 2, SHOE);
        m.box(0, 21, -2, 4, 24, 2, SHOE);
    }
}
