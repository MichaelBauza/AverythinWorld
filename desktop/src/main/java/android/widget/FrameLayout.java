package android.widget;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

public class FrameLayout extends ViewGroup {
    public static class LayoutParams extends ViewGroup.MarginLayoutParams {
        public static final int MATCH_PARENT = -1, WRAP_CONTENT = -2;
        public int gravity;
        public LayoutParams(int w, int h) { super(w, h); }
        public LayoutParams(int w, int h, int g) { super(w, h); gravity = g; }
    }
    public FrameLayout(Context c) { super(c); }
    @Override protected MarginLayoutParams defaults(ViewGroup.LayoutParams p) {
        if (p instanceof LayoutParams) return (LayoutParams) p;
        LayoutParams q = new LayoutParams(p == null ? -1 : p.width, p == null ? -1 : p.height);
        if (p instanceof MarginLayoutParams) { MarginLayoutParams m = (MarginLayoutParams) p; q.setMargins(m.leftMargin, m.topMargin, m.rightMargin, m.bottomMargin); }
        return q;
    }
    @Override protected void onMeasure(int w, int h) {
        int mw = 0, mh = 0;
        for (View v : kids) {
            if (v.getVisibility() == GONE) continue;
            MarginLayoutParams p = lp(v);
            int ux = padL + padR + p.leftMargin + p.rightMargin, uy = padT + padB + p.topMargin + p.bottomMargin;
            v.measure(childSpec(w, ux, p.width), childSpec(h, uy, p.height));
            mw = Math.max(mw, v.getMeasuredWidth() + ux); mh = Math.max(mh, v.getMeasuredHeight() + uy);
        }
        int rw = resolveSize(Math.max(mw, getMinimumWidth()), w), rh = resolveSize(Math.max(mh, getMinimumHeight()), h);
        setMeasuredDimension(rw, rh);
        // Children that fill a wrapped frame are stretched to its final size.
        for (View v : kids) {
            if (v.getVisibility() == GONE) continue;
            MarginLayoutParams p = lp(v);
            boolean fw = p.width == -1 && MeasureSpec.getMode(w) != MeasureSpec.EXACTLY, fh = p.height == -1 && MeasureSpec.getMode(h) != MeasureSpec.EXACTLY;
            if (!fw && !fh) continue;
            int cw = fw ? rw - padL - padR - p.leftMargin - p.rightMargin : v.getMeasuredWidth();
            int ch = fh ? rh - padT - padB - p.topMargin - p.bottomMargin : v.getMeasuredHeight();
            v.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
        }
    }
    @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
        for (View v : kids) {
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            int fx = r - l - padL - padR - p.leftMargin - p.rightMargin - v.getMeasuredWidth();
            int fy = b - t - padT - padB - p.topMargin - p.bottomMargin - v.getMeasuredHeight();
            place(v, padL + p.leftMargin + Gravity.offX(p.gravity, fx), padT + p.topMargin + Gravity.offY(p.gravity, fy));
        }
    }
}
