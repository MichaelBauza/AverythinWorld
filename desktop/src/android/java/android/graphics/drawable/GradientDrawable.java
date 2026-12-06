package android.graphics.drawable;

import android.graphics.*;

public class GradientDrawable extends Drawable {
    public static final int RECTANGLE = 0, OVAL = 1;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float radius; private int w = -1, h = -1, strokeW, strokeC, kind;
    public void setColor(int c) { p.setColor(c); }
    public float getCornerRadius() { return radius; }
    public void setCornerRadius(float r) { radius = r; }
    public void setSize(int w, int h) { this.w = w; this.h = h; }
    public void setStroke(int w, int c) { strokeW = w; strokeC = c; }
    public int getShape() { return kind; }
    public void setShape(int k) { kind = k; }
    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        if (kind == OVAL) c.drawOval(b.left, b.top, b.right, b.bottom, p);
        else if (radius > 0) c.drawRoundRect(b.left, b.top, b.right, b.bottom, radius, radius, p);
        else c.drawRect(b, p);
        if (strokeW > 0) {
            Paint s = new Paint(Paint.ANTI_ALIAS_FLAG); s.setStyle(Paint.Style.STROKE); s.setStrokeWidth(strokeW); s.setColor(strokeC);
            float k = strokeW / 2f;
            c.drawRoundRect(b.left + k, b.top + k, b.right - k, b.bottom - k, radius, radius, s);
        }
    }
    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return w; }
    @Override public int getIntrinsicHeight() { return h; }
}
