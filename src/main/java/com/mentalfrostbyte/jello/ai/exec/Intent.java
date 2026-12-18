package com.mentalfrostbyte.jello.ai.exec;

/**
 * What the player should do this tick: which way to move, where to look and one hand action. Movement is a world
 * direction, so the player can look one way and walk another (backing to an edge while looking down at it); the
 * input driver turns it into W/A/S/D for the current look. Reused: {@link #clear()} each tick.
 */
public final class Intent {

    public enum Act {
        NONE,
        /** Break {@link #actPos}, hitting face {@link #actFace}. */
        BREAK,
        /** Place a block against face {@link #actFace} of {@link #actPos}. */
        PLACE,
        /** Use (right click) {@link #actPos}: doors and gates. */
        USE
    }

    /** World yaw to move toward, Minecraft degrees; NaN to stand still. */
    public float moveYaw;
    public boolean jump;
    public boolean sneak;
    public boolean sprint;
    /** Where to look; NaN yaw = along the movement (or keep the current look when standing). */
    public float lookYaw;
    public float lookPitch;
    public Act act;
    public long actPos;
    /** Face of {@link #actPos}, Minecraft's 3D data value: 0 down, 1 up, 2 north, 3 south, 4 west, 5 east. */
    public int actFace;
    /** The point to aim at for the act. */
    public double aimX;
    public double aimY;
    public double aimZ;

    public Intent() {
        this.clear();
    }

    public void clear() {
        this.moveYaw = Float.NaN;
        this.jump = false;
        this.sneak = false;
        this.sprint = false;
        this.lookYaw = Float.NaN;
        this.lookPitch = Float.NaN;
        this.act = Act.NONE;
        this.actPos = 0;
        this.actFace = -1;
        this.aimX = this.aimY = this.aimZ = 0;
    }

    public boolean moving() {
        return !Float.isNaN(this.moveYaw);
    }

    void act(Act act, long pos, int face, double x, double y, double z) {
        this.act = act;
        this.actPos = pos;
        this.actFace = face;
        this.aimX = x;
        this.aimY = y;
        this.aimZ = z;
    }
}
