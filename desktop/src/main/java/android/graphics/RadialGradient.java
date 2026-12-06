package android.graphics;

import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;

public class RadialGradient extends Shader {
    final java.awt.Paint paint;

    public RadialGradient(float x, float y, float r, int[] colors, float[] stops, TileMode t) {
        java.awt.Color[] c = new java.awt.Color[colors.length];
        for (int i = 0; i < c.length; i++) {
            int v = colors[i];
            if (v >>> 24 == 0 && i > 0) v = colors[i - 1] & 0xFFFFFF;    // fade out in the same colour, not through black
            c[i] = new java.awt.Color(v, true);
        }
        float[] f = stops;
        if (f == null) { f = new float[c.length]; for (int i = 0; i < f.length; i++) f[i] = i / (float) (f.length - 1); }
        paint = new RadialGradientPaint(x, y, Math.max(0.01f, r), f, c, MultipleGradientPaint.CycleMethod.NO_CYCLE);
    }
    public RadialGradient(float x, float y, float r, int a, int b, TileMode t) { this(x, y, r, new int[]{a, b}, null, t); }
}
