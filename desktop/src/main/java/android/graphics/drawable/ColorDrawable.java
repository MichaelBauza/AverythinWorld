package android.graphics.drawable;

import android.graphics.*;

public class ColorDrawable extends Drawable {
    private int color;
    public ColorDrawable(int c) { color = c; }
    @Override public void draw(Canvas c) { Paint p = new Paint(); p.setColor(color); c.drawRect(getBounds(), p); }
    @Override public void setAlpha(int a) { color = (color & 0xFFFFFF) | (a << 24); }
    @Override public void setColorFilter(ColorFilter f) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
