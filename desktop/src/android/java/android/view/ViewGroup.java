package android.view;

import android.content.Context;
import android.graphics.Canvas;
import java.util.ArrayList;

public abstract class ViewGroup extends View {
    public static class LayoutParams {
        public static final int MATCH_PARENT = -1, WRAP_CONTENT = -2;
        public int width, height;
        public LayoutParams(int w, int h) { width = w; height = h; }
    }
    public static class MarginLayoutParams extends LayoutParams {
        public int leftMargin, topMargin, rightMargin, bottomMargin;
        public MarginLayoutParams(int w, int h) { super(w, h); }
        public void setMargins(int l, int t, int r, int b) { leftMargin = l; topMargin = t; rightMargin = r; bottomMargin = b; }
    }

    protected final ArrayList<View> kids = new ArrayList<>();
    private View target;

    public ViewGroup(Context c) { super(c); }

    protected abstract MarginLayoutParams defaults(LayoutParams from);

    public void addView(View v) { addView(v, v.getLayoutParams()); }
    public void addView(View v, LayoutParams p) { addView(v, -1, p); }
    public void addView(View v, int index) { addView(v, index, v.getLayoutParams()); }
    public void addView(View v, int index, LayoutParams p) {
        if (v.parent != null) throw new IllegalStateException("The specified child already has a parent.");
        v.setLayoutParams(defaults(p));
        v.parent = this;
        kids.add(index < 0 ? kids.size() : index, v);
        requestLayout();
    }
    public void removeView(View v) { if (kids.remove(v)) { v.parent = null; if (target == v) target = null; requestLayout(); } }
    public void removeAllViews() { for (View v : kids) v.parent = null; kids.clear(); target = null; requestLayout(); }
    public int getChildCount() { return kids.size(); }
    public View getChildAt(int i) { return i >= 0 && i < kids.size() ? kids.get(i) : null; }
    public int indexOfChild(View v) { return kids.indexOf(v); }

    protected static MarginLayoutParams lp(View v) { return (MarginLayoutParams) v.getLayoutParams(); }

    /** What a child may be, given the parent's limits, what is already used up, and what the child asked for. */
    protected static int childSpec(int spec, int used, int want) {
        int mode = MeasureSpec.getMode(spec), size = Math.max(0, MeasureSpec.getSize(spec) - used);
        if (want >= 0) return MeasureSpec.makeMeasureSpec(want, MeasureSpec.EXACTLY);
        if (mode == MeasureSpec.UNSPECIFIED) return MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        if (want == LayoutParams.MATCH_PARENT) return MeasureSpec.makeMeasureSpec(size, mode);
        return MeasureSpec.makeMeasureSpec(size, MeasureSpec.AT_MOST);
    }

    protected void place(View v, int x, int y) { v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight()); }

    @Override protected void dispatchDraw(Canvas c) {
        for (int i = 0; i < kids.size(); i++) {
            View v = kids.get(i);
            if (v.getVisibility() != VISIBLE || v == live) continue;
            if (v.top - scrollY >= height || v.top + v.height - scrollY <= 0 || v.left - scrollX >= width || v.left + v.width - scrollX <= 0) continue;
            c.save();
            c.translate(v.left - scrollX, v.top - scrollY);
            v.draw(c);
            c.restore();
        }
    }

    private boolean inside(View v, float x, float y) {
        x += scrollX; y += scrollY;
        return v.getVisibility() == VISIBLE && x >= v.left && y >= v.top && x < v.left + v.width && y < v.top + v.height;
    }

    public boolean onInterceptTouchEvent(MotionEvent e) { return false; }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.action == MotionEvent.ACTION_DOWN) {
            target = null;
            if (!onInterceptTouchEvent(e)) for (int i = kids.size() - 1; i >= 0; i--) {
                View v = kids.get(i);
                if (inside(v, e.x, e.y) && v.dispatchTouchEvent(e.at(scrollX - v.left, scrollY - v.top))) { target = v; return true; }
            }
            return super.dispatchTouchEvent(e);
        }
        View t = target;
        if (t == null) return super.dispatchTouchEvent(e);
        if (onInterceptTouchEvent(e)) {
            t.dispatchTouchEvent(e.as(MotionEvent.ACTION_CANCEL).at(scrollX - t.left, scrollY - t.top));
            target = null;
            return true;
        }
        if (e.action != MotionEvent.ACTION_MOVE) target = null;
        return t.dispatchTouchEvent(e.at(scrollX - t.left, scrollY - t.top));
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        for (int i = kids.size() - 1; i >= 0; i--) {
            View v = kids.get(i);
            if (inside(v, e.x, e.y) && v.dispatchGenericMotionEvent(e.at(scrollX - v.left, scrollY - v.top))) return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    @Override public boolean hot(float x, float y) {
        for (int i = kids.size() - 1; i >= 0; i--) {
            View v = kids.get(i);
            if (!inside(v, x, y)) continue;
            if (v.hot(x + scrollX - v.left, y + scrollY - v.top)) return true;
            if (v.isClickable()) return false;
        }
        return super.hot(x, y);
    }
}
