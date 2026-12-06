package android.widget;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

public class LinearLayout extends ViewGroup {
    public static final int HORIZONTAL = 0, VERTICAL = 1;
    public static class LayoutParams extends ViewGroup.MarginLayoutParams {
        public static final int MATCH_PARENT = -1, WRAP_CONTENT = -2;
        public float weight; public int gravity = -1;
        public LayoutParams(int w, int h) { super(w, h); }
        public LayoutParams(int w, int h, float weight) { super(w, h); this.weight = weight; }
    }
    private int orientation = HORIZONTAL, gravity = Gravity.TOP | Gravity.START;
    public LinearLayout(Context c) { super(c); }
    public int getOrientation() { return orientation; }
    public void setOrientation(int o) { orientation = o; requestLayout(); }
    public int getGravity() { return gravity; }
    public void setGravity(int g) { if ((g & 7) == 0) g |= Gravity.START; if ((g & 112) == 0) g |= Gravity.TOP; gravity = g; requestLayout(); }
    @Override protected MarginLayoutParams defaults(ViewGroup.LayoutParams p) {
        if (p instanceof LayoutParams) return (LayoutParams) p;
        if (p == null) return new LayoutParams(orientation == VERTICAL ? -1 : -2, -2);
        LayoutParams q = new LayoutParams(p.width, p.height);
        if (p instanceof MarginLayoutParams) { MarginLayoutParams m = (MarginLayoutParams) p; q.setMargins(m.leftMargin, m.topMargin, m.rightMargin, m.bottomMargin); }
        return q;
    }

    @Override protected void onMeasure(int w, int h) {
        boolean vert = orientation == VERTICAL;
        int main = vert ? h : w, cross = vert ? w : h;
        int padM = vert ? padT + padB : padL + padR, padC = vert ? padL + padR : padT + padB;
        boolean exact = MeasureSpec.getMode(main) == MeasureSpec.EXACTLY, bounded = MeasureSpec.getMode(main) != MeasureSpec.UNSPECIFIED;
        int used = padM, maxC = 0;
        float weights = 0;
        boolean stretch = false;
        for (View v : kids) {
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            int mm = vert ? p.topMargin + p.bottomMargin : p.leftMargin + p.rightMargin, mc = vert ? p.leftMargin + p.rightMargin : p.topMargin + p.bottomMargin;
            int wantM = vert ? p.height : p.width, wantC = vert ? p.width : p.height;
            weights += p.weight;
            if (wantC == -1 && MeasureSpec.getMode(cross) != MeasureSpec.EXACTLY) stretch = true;
            if (p.weight > 0 && wantM == 0 && bounded) { used += mm; continue; }
            int sm = childSpec(main, used + mm, wantM == 0 && p.weight > 0 ? -2 : wantM), sc = childSpec(cross, padC + mc, wantC);
            v.measure(vert ? sc : sm, vert ? sm : sc);
            used += mm + (vert ? v.getMeasuredHeight() : v.getMeasuredWidth());
            maxC = Math.max(maxC, mc + (vert ? v.getMeasuredWidth() : v.getMeasuredHeight()));
        }
        int total = exact ? MeasureSpec.getSize(main) : weights > 0 && bounded ? MeasureSpec.getSize(main) : resolveSize(used, main);
        if (weights > 0 && bounded) {
            int free = total - used; float left = weights;
            for (View v : kids) {
                LayoutParams p = (LayoutParams) v.getLayoutParams();
                if (v.getVisibility() == GONE || p.weight <= 0) continue;
                int wantM = vert ? p.height : p.width, wantC = vert ? p.width : p.height;
                int mc = vert ? p.leftMargin + p.rightMargin : p.topMargin + p.bottomMargin;
                int share = Math.round(free * p.weight / left); free -= share; left -= p.weight;
                int size = Math.max(0, share + (wantM == 0 ? 0 : vert ? v.getMeasuredHeight() : v.getMeasuredWidth()));
                int sm = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY), sc = childSpec(cross, padC + mc, wantC);
                v.measure(vert ? sc : sm, vert ? sm : sc);
                maxC = Math.max(maxC, mc + (vert ? v.getMeasuredWidth() : v.getMeasuredHeight()));
            }
        }
        int c = resolveSize(Math.max(maxC + padC, vert ? getMinimumWidth() : getMinimumHeight()), cross);
        total = Math.max(total, exact ? 0 : resolveSize(vert ? getMinimumHeight() : getMinimumWidth(), main));
        setMeasuredDimension(vert ? c : total, vert ? total : c);
        if (stretch) for (View v : kids) {
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            if (v.getVisibility() == GONE || (vert ? p.width : p.height) != -1) continue;
            int mc = vert ? p.leftMargin + p.rightMargin : p.topMargin + p.bottomMargin;
            int sc = MeasureSpec.makeMeasureSpec(c - padC - mc, MeasureSpec.EXACTLY), sm = MeasureSpec.makeMeasureSpec(vert ? v.getMeasuredHeight() : v.getMeasuredWidth(), MeasureSpec.EXACTLY);
            // A wrapped row can re-wrap its text once its width is known, so let its height be free.
            if (vert && p.height == -2) sm = childSpec(h, padM + p.topMargin + p.bottomMargin, -2);
            v.measure(vert ? sc : sm, vert ? sm : sc);
        }
    }

    @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
        boolean vert = orientation == VERTICAL;
        int w = r - l, h = b - t, sum = 0;
        for (View v : kids) if (v.getVisibility() != GONE) { MarginLayoutParams p = lp(v); sum += vert ? v.getMeasuredHeight() + p.topMargin + p.bottomMargin : v.getMeasuredWidth() + p.leftMargin + p.rightMargin; }
        int at = vert ? padT + Gravity.offY(gravity, Math.max(0, h - padT - padB - sum)) : padL + Gravity.offX(gravity, Math.max(0, w - padL - padR - sum));
        for (View v : kids) {
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            int g = p.gravity < 0 ? gravity : p.gravity;
            if (vert) {
                place(v, padL + p.leftMargin + Gravity.offX(g, w - padL - padR - p.leftMargin - p.rightMargin - v.getMeasuredWidth()), at + p.topMargin);
                at += p.topMargin + v.getMeasuredHeight() + p.bottomMargin;
            } else {
                place(v, at + p.leftMargin, padT + p.topMargin + Gravity.offY(g, h - padT - padB - p.topMargin - p.bottomMargin - v.getMeasuredHeight()));
                at += p.leftMargin + v.getMeasuredWidth() + p.rightMargin;
            }
        }
    }
}
