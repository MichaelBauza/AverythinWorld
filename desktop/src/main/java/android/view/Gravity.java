package android.view;

public class Gravity {
    public static final int NO_GRAVITY = 0, CENTER_HORIZONTAL = 1, LEFT = 3, RIGHT = 5, START = 3, END = 5, CENTER_VERTICAL = 16, TOP = 48, BOTTOM = 80, CENTER = 17;
    /** How much of the free space goes before the content: 0, 1/2 or all of it. */
    static int x(int g, int free) { int h = g & 7; return h == 5 ? free : h == 1 ? free / 2 : 0; }
    static int y(int g, int free) { int v = g & 112; return v == 80 ? free : v == 16 ? free / 2 : 0; }
    public static int offX(int g, int free) { return x(g, free); }
    public static int offY(int g, int free) { return y(g, free); }
}
