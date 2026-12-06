package android.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

public class SeekBar extends View {
    public interface OnSeekBarChangeListener {
        void onProgressChanged(SeekBar s, int p, boolean user);
        void onStartTrackingTouch(SeekBar s);
        void onStopTrackingTouch(SeekBar s);
    }
    private int max = 100, progress, color = 0xFFDCE6F5;
    private OnSeekBarChangeListener l;
    private final Paint p = new Paint();
    public SeekBar(Context c) { super(c); setClickable(true); }
    public int getMax() { return max; }
    public void setMax(int m) { max = m; }
    public int getProgress() { return progress; }
    public void setProgress(int v) { progress = Math.max(0, Math.min(max, v)); invalidate(); }
    public ColorStateList getProgressTintList() { return ColorStateList.valueOf(color); }
    public void setProgressTintList(ColorStateList c) { color = c.color; }
    public ColorStateList getThumbTintList() { return ColorStateList.valueOf(color); }
    public void setThumbTintList(ColorStateList c) {}
    public void setOnSeekBarChangeListener(OnSeekBarChangeListener l) { this.l = l; }
    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), resolveSize((int) (30 * Resources.METRICS.density), h)); }
    @Override protected void onDraw(Canvas c) {
        float d = Resources.METRICS.density, e = 12 * d, w = getWidth() - 2 * e, y = getHeight() / 2f, x = e + w * progress / max;
        p.setColor(0xFF0F1020); c.drawRect(e, y - 3 * d, e + w, y + 3 * d, p);
        p.setColor(color); c.drawRect(e, y - 2 * d, x, y + 2 * d, p);
        c.drawRect(x - 4 * d, y - 8 * d, x + 4 * d, y + 8 * d, p);
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_CANCEL) return true;
        if (e.getAction() == MotionEvent.ACTION_DOWN && l != null) l.onStartTrackingTouch(this);
        float m = 12 * Resources.METRICS.density;
        setProgress(Math.round((e.getX() - m) / Math.max(1f, getWidth() - 2 * m) * max));
        if (l != null) { l.onProgressChanged(this, progress, true); if (e.getAction() == MotionEvent.ACTION_UP) l.onStopTrackingTouch(this); }
        return true;
    }
    @Override public boolean hot(float x, float y) { return true; }
}
