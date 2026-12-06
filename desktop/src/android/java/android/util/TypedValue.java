package android.util;

public class TypedValue {
    public static final int COMPLEX_UNIT_PX = 0, COMPLEX_UNIT_DIP = 1, COMPLEX_UNIT_SP = 2;
    /** Monitors have far fewer pixels per letter than phones, and the pixel font needs them. */
    private static final float TEXT_SCALE = 1.15f;
    public static float applyDimension(int unit, float v, DisplayMetrics m) { return unit == COMPLEX_UNIT_PX ? v : v * m.density * (unit == COMPLEX_UNIT_SP ? TEXT_SCALE : 1f); }
}
