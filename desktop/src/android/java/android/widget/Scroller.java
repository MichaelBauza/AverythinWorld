package android.widget;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** Shared by the two scroll views: mouse wheel, dragging, and a slim bar that shows there is more. */
abstract class Scroller extends FrameLayout {
    private final boolean vert;
    private float downX, downY, last;
    private boolean drag, barDrag;
    private final Paint bar = new Paint();

    private final int gutter;     // room on the right for the bar, so it never covers the text

    Scroller(Context c, boolean vert) { super(c); this.vert = vert; gutter = vert ? Math.round(9 * Resources.METRICS.density) : 0; }

    private View kid() { return kids.isEmpty() ? null : kids.get(0); }
    private int range() { View k = kid(); return k == null ? 0 : Math.max(0, vert ? k.getHeight() + padT + padB - getHeight() : k.getWidth() + padL + padR - getWidth()); }

    @Override public void scrollTo(int x, int y) {
        int r = range();
        super.scrollTo(vert ? 0 : Math.max(0, Math.min(r, x)), vert ? Math.max(0, Math.min(r, y)) : 0);
    }
    private void by(float d) { scrollTo(Math.round(scrollX + d), Math.round(scrollY + d)); }
    public void smoothScrollTo(int x, int y) { scrollTo(x, y); }
    public boolean fullScroll(int dir) { scrollTo(1 << 28, 1 << 28); return true; }

    @Override protected void onMeasure(int w, int h) {
        View k = kid();
        if (k == null) { setMeasuredDimension(resolveSize(0, w), resolveSize(0, h)); return; }
        MarginLayoutParams p = lp(k);
        int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        k.measure(vert ? childSpec(w, padL + padR + gutter, p.width) : free, vert ? free : childSpec(h, padT + padB, p.height));
        setMeasuredDimension(resolveSize(k.getMeasuredWidth() + padL + padR + gutter, w), resolveSize(k.getMeasuredHeight() + padT + padB, h));
    }
    @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
        if (kid() != null) place(kid(), padL, padT);
        scrollTo(scrollX, scrollY);
    }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        int r = range();
        if (!vert || r <= 0) return;
        float d = Resources.METRICS.density, h = getHeight(), len = Math.max(24 * d, h * h / (h + r)), at = (h - len) * scrollY / r;
        bar.setColor(0x66DCE6F5);
        c.drawRect(getWidth() - 3 * d, at, getWidth(), at + len, bar);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (super.dispatchGenericMotionEvent(e)) return true;
        if (range() <= 0) return false;
        // A sideways row inside a scrolling page leaves the wheel to the page; drag it instead.
        if (!vert) for (View v = getParent(); v != null; v = v.getParent()) if (v instanceof Scroller && ((Scroller) v).range() > 0) return false;
        by(-e.getAxisValue(MotionEvent.AXIS_VSCROLL) * 64f * Resources.METRICS.density);
        return true;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        float p = vert ? e.getY() : e.getX();
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            downX = e.getX(); downY = e.getY(); last = p; drag = false;
            barDrag = vert && range() > 0 && e.getX() > getWidth() - 10 * Resources.METRICS.density;
            return barDrag;
        }
        if (e.getAction() != MotionEvent.ACTION_MOVE || range() <= 0) return false;
        float along = Math.abs(p - (vert ? downY : downX)), off = Math.abs(vert ? e.getX() - downX : e.getY() - downY);
        if (along > 8 * Resources.METRICS.density && along > off) { drag = true; last = p; return true; }
        return false;
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        float p = vert ? e.getY() : e.getX();
        if (e.getAction() == MotionEvent.ACTION_DOWN) { last = p; drag = true; return range() > 0; }
        if (e.getAction() == MotionEvent.ACTION_MOVE && drag) {
            by(barDrag ? (p - last) * (getHeight() + range()) / Math.max(1f, getHeight()) : last - p);
            last = p;
        }
        return true;
    }
}
