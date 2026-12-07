package android.view;

public class KeyEvent {
    public static final int KEYCODE_0 = 7, KEYCODE_1 = 8, KEYCODE_2 = 9, KEYCODE_3 = 10, KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20, KEYCODE_DPAD_LEFT = 21, KEYCODE_DPAD_RIGHT = 22,
        KEYCODE_A = 29, KEYCODE_TAB = 61, KEYCODE_SPACE = 62, KEYCODE_MINUS = 69, KEYCODE_EQUALS = 70, KEYCODE_PAGE_UP = 92, KEYCODE_PAGE_DOWN = 93, KEYCODE_ESCAPE = 111, KEYCODE_MOVE_HOME = 122, KEYCODE_F5 = 135,
        KEYCODE_B = 30, KEYCODE_C = 31, KEYCODE_D = 32, KEYCODE_F = 34, KEYCODE_G = 35, KEYCODE_J = 38, KEYCODE_L = 40, KEYCODE_N = 42, KEYCODE_X = 52, KEYCODE_ENTER = 66, KEYCODE_P = 44, KEYCODE_R = 46, KEYCODE_S = 47, KEYCODE_T = 48, KEYCODE_W = 51;
    private final int repeat; private final boolean shift;
    public KeyEvent(int repeat, boolean shift) { this.repeat = repeat; this.shift = shift; }
    public int getRepeatCount() { return repeat; }
    public boolean isShiftPressed() { return shift; }
}
