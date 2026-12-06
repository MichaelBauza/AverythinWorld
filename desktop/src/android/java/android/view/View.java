package android.view;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;

public class View {
    public static final int VISIBLE = 0, INVISIBLE = 4, GONE = 8, FOCUS_UP = 33, FOCUS_DOWN = 130;
    /** Set when the interface needs measuring again, or drawing again. The map is drawn every frame anyway, so it never marks the interface. */
    public static boolean layoutDirty = true, uiDirty = true;
    public static View live;

    public interface OnClickListener { void onClick(View v); }
    public interface OnLongClickListener { boolean onLongClick(View v); }
    public interface OnTouchListener { boolean onTouch(View v, MotionEvent e); }

    public static class MeasureSpec {
        public static final int UNSPECIFIED = 0, EXACTLY = 1 << 30, AT_MOST = 2 << 30;
        public static int makeMeasureSpec(int size, int mode) { return (Math.max(0, size) & 0x3FFFFFFF) | mode; }
        public static int getSize(int s) { return s & 0x3FFFFFFF; }
        public static int getMode(int s) { return s & 0xC0000000; }
    }

    private final Context ctx;
    ViewGroup parent;
    private ViewGroup.LayoutParams lp;
    int left, top, width, height;
    private int mw, mh, specW = -1, specH = -1;
    private boolean force = true;
    protected int padL, padT, padR, padB;
    private int vis = VISIBLE, minW, minH;
    private float alpha = 1f;
    private boolean clickable, pressed, enabled = true;
    private Drawable bg;
    private OnClickListener click;
    private OnTouchListener touch;
    private Object tag;
    protected int scrollX, scrollY;

    public View(Context c) { ctx = c; }

    static float slop() { return 6f * Resources.METRICS.density; }

    public final Context getContext() { return ctx; }
    public Resources getResources() { return ctx.getResources(); }
    public ViewGroup getParent() { return parent; }
    public ViewGroup.LayoutParams getLayoutParams() { return lp; }
    public void setLayoutParams(ViewGroup.LayoutParams p) { lp = p; requestLayout(); }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public int getLeft() { return left; }
    public int getTop() { return top; }
    public int getMeasuredWidth() { return mw; }
    public int getMeasuredHeight() { return mh; }
    public int getPaddingLeft() { return padL; }
    public int getPaddingTop() { return padT; }
    public int getPaddingRight() { return padR; }
    public int getPaddingBottom() { return padB; }
    public void setPadding(int l, int t, int r, int b) { padL = l; padT = t; padR = r; padB = b; requestLayout(); }
    public int getVisibility() { return vis; }
    public void setVisibility(int v) { if (v != vis) { vis = v; requestLayout(); } }
    public float getAlpha() { return alpha; }
    public void setAlpha(float a) { if (a != alpha) { alpha = a; invalidate(); } }
    public boolean isClickable() { return clickable; }
    public void setClickable(boolean c) { clickable = c; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean e) { enabled = e; invalidate(); }
    public boolean isPressed() { return pressed; }
    public Object getTag() { return tag; }
    public void setTag(Object t) { tag = t; }
    public Drawable getBackground() { return bg; }
    public void setBackground(Drawable d) { bg = d; invalidate(); }
    public void setBackgroundColor(int c) { setBackground(new ColorDrawable(c)); }
    public void setMinimumWidth(int w) { minW = w; requestLayout(); }
    public void setMinimumHeight(int h) { minH = h; requestLayout(); }
    public int getMinimumWidth() { return minW; }
    public int getMinimumHeight() { return minH; }
    public void setOnClickListener(OnClickListener l) { click = l; clickable = true; }
    public boolean hasOnClickListeners() { return click != null; }
    public void setOnTouchListener(OnTouchListener l) { touch = l; }
    public boolean performClick() { if (click == null) return false; click.onClick(this); return true; }
    public boolean post(Runnable r) { return new Handler(Looper.getMainLooper()).post(r); }
    public boolean postDelayed(Runnable r, long ms) { return new Handler(Looper.getMainLooper()).postDelayed(r, ms); }
    public boolean isVerticalScrollBarEnabled() { return true; }
    public void setVerticalScrollBarEnabled(boolean b) {}
    public boolean isHorizontalScrollBarEnabled() { return true; }
    public void setHorizontalScrollBarEnabled(boolean b) {}
    public int getScrollX() { return scrollX; }
    public int getScrollY() { return scrollY; }
    public void scrollTo(int x, int y) { if (x != scrollX || y != scrollY) { scrollX = x; scrollY = y; invalidate(); } }

    public void invalidate() { if (this != live) uiDirty = true; }

    public void requestLayout() {
        for (View v = this; v != null; v = v.parent) v.force = true;
        layoutDirty = true; uiDirty = true;
    }

    // ------------------------------------------------------------------ measure and layout

    public final void measure(int w, int h) {
        if (!force && w == specW && h == specH) return;
        specW = w; specH = h;
        onMeasure(w, h);
        force = false;
    }

    protected void onMeasure(int w, int h) { setMeasuredDimension(size(minW, w, true), size(minH, h, true)); }

    /** A plain view fills what it is offered; anything with content takes only what it needs. */
    private static int size(int want, int spec, boolean fill) {
        int m = MeasureSpec.getMode(spec), s = MeasureSpec.getSize(spec);
        return m == MeasureSpec.EXACTLY ? s : m == MeasureSpec.AT_MOST ? (fill ? s : Math.min(want, s)) : want;
    }
    protected static int resolveSize(int want, int spec) { return size(want, spec, false); }

    protected final void setMeasuredDimension(int w, int h) { mw = w; mh = h; }

    public void layout(int l, int t, int r, int b) {
        left = l; top = t;
        boolean changed = width != r - l || height != b - t;
        int ow = width, oh = height;
        width = r - l; height = b - t;
        if (changed) onSizeChanged(width, height, ow, oh);
        onLayout(changed, l, t, r, b);
    }
    protected void onLayout(boolean changed, int l, int t, int r, int b) {}
    protected void onSizeChanged(int w, int h, int ow, int oh) {}

    // ------------------------------------------------------------------ drawing

    protected void onDraw(Canvas c) {}
    protected void dispatchDraw(Canvas c) {}

    /** Draw with the canvas origin already at this view's corner. */
    public void draw(Canvas c) {
        if (alpha <= 0.004f) return;
        c.save();
        if (c.clipRect(0, 0, width, height)) {
            boolean layer = alpha < 0.996f;
            if (layer) c.saveLayerAlpha(0, 0, width, height, (int) (alpha * 255));
            if (bg != null) { bg.setBounds(0, 0, width, height); bg.draw(c); }
            onDraw(c);
            dispatchDraw(c);
            if (layer) c.restore();
        }
        c.restore();
    }

    // ------------------------------------------------------------------ input

    public boolean dispatchTouchEvent(MotionEvent e) {
        if (touch != null && touch.onTouch(this, e)) return true;
        return onTouchEvent(e);
    }

    public boolean onTouchEvent(MotionEvent e) {
        if (!clickable) return false;
        if (!enabled) return true;
        boolean in = e.x >= 0 && e.y >= 0 && e.x < width && e.y < height;
        switch (e.action) {
            case MotionEvent.ACTION_DOWN: press(true); break;
            case MotionEvent.ACTION_MOVE: if (!in) press(false); break;
            case MotionEvent.ACTION_UP: { boolean was = pressed; press(false); if (was && in) performClick(); break; }
            default: press(false);
        }
        return true;
    }
    private void press(boolean p) { if (pressed != p) { pressed = p; invalidate(); } }

    /** The mouse wheel. Panels swallow it so the map behind them does not zoom. */
    public boolean dispatchGenericMotionEvent(MotionEvent e) { return onGenericMotionEvent(e) || clickable; }
    public boolean onGenericMotionEvent(MotionEvent e) { return false; }

    /** Is there something to click at this point (for the hand cursor)? */
    public boolean hot(float x, float y) { return click != null && enabled; }
}
