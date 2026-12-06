package android.graphics.drawable;

import android.graphics.*;

public abstract class Drawable {
    private final Rect bounds = new Rect();
    public abstract void draw(Canvas c);
    public abstract void setAlpha(int a);
    public abstract void setColorFilter(ColorFilter f);
    public abstract int getOpacity();
    public final Rect getBounds() { return bounds; }
    public void setBounds(int l, int t, int r, int b) { bounds.set(l, t, r, b); }
    public int getIntrinsicWidth() { return -1; }
    public int getIntrinsicHeight() { return -1; }
}
