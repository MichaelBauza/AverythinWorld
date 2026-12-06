package android.graphics;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayDeque;
import java.util.ArrayList;

/** android.graphics.Canvas on Java2D. Straight rectangles, ovals and bitmaps are drawn by hand because the pixel-art world is made of thousands of them. */
public class Canvas {
    private Surface s;
    private AffineTransform m = new AffineTransform();
    private int cl, ct, cr, cb;          // clip rectangle in device pixels
    private Area clipShape;              // extra clip, in device pixels
    private boolean dirty = true;

    private static final class State { AffineTransform m; int cl, ct, cr, cb; Area shape; Surface layerOf; int alpha, ll, lt, lr, lb; }
    private final ArrayDeque<State> stack = new ArrayDeque<>();
    private final ArrayList<Surface> pool = new ArrayList<>();

    public Canvas(Bitmap b) { this(b.s); }
    public Canvas(Surface s) { this.s = s; cr = s.w; cb = s.h; }

    private boolean straight() { return m.getShearX() == 0 && m.getShearY() == 0 && m.getScaleX() > 0 && m.getScaleY() > 0; }

    // ------------------------------------------------------------------ state

    public int save() {
        State st = new State();
        st.m = new AffineTransform(m); st.cl = cl; st.ct = ct; st.cr = cr; st.cb = cb; st.shape = clipShape;
        stack.push(st);
        return stack.size();
    }

    public int saveLayerAlpha(float l, float t, float r, float b, int alpha) {
        int n = save();
        State st = stack.peek();
        Rectangle2D d = m.createTransformedShape(new Rectangle2D.Float(l, t, r - l, b - t)).getBounds2D();
        cl = Math.max(cl, (int) Math.floor(d.getMinX())); ct = Math.max(ct, (int) Math.floor(d.getMinY()));
        cr = Math.max(cl, Math.min(cr, (int) Math.ceil(d.getMaxX()))); cb = Math.max(ct, Math.min(cb, (int) Math.ceil(d.getMaxY())));
        st.layerOf = s; st.alpha = alpha; st.ll = cl; st.lt = ct; st.lr = cr; st.lb = cb;
        Surface lay = null;
        for (int i = pool.size() - 1; i >= 0; i--) if (pool.get(i).w == s.w && pool.get(i).h == s.h) { lay = pool.remove(i); break; }
        if (lay == null) { for (Surface p : pool) p.dispose(); pool.clear(); lay = new Surface(s.w, s.h); }
        lay.fill(cl, ct, cr, cb, 0, PorterDuff.Mode.CLEAR);
        s = lay; dirty = true;
        return n;
    }

    public void restore() {
        if (stack.isEmpty()) return;
        State st = stack.pop();
        if (st.layerOf != null) {
            Surface lay = s;
            s = st.layerOf;
            s.composite(lay, st.ll, st.lt, st.lr, st.lb, st.alpha);
            pool.add(lay);
        }
        m = st.m; cl = st.cl; ct = st.ct; cr = st.cr; cb = st.cb; clipShape = st.shape; dirty = true;
    }

    public void translate(float x, float y) { m.translate(x, y); dirty = true; }
    public void scale(float x, float y) { m.scale(x, y); dirty = true; }
    public void scale(float x, float y, float px, float py) { m.translate(px, py); m.scale(x, y); m.translate(-px, -py); dirty = true; }
    public void rotate(float deg) { m.rotate(Math.toRadians(deg)); dirty = true; }
    public void rotate(float deg, float px, float py) { m.rotate(Math.toRadians(deg), px, py); dirty = true; }

    public boolean clipRect(float l, float t, float r, float b) {
        Shape d = m.createTransformedShape(new Rectangle2D.Float(l, t, r - l, b - t));
        if (!straight()) return clipDevice(d);
        Rectangle2D q = d.getBounds2D();
        cl = Math.max(cl, (int) Math.round(q.getMinX())); ct = Math.max(ct, (int) Math.round(q.getMinY()));
        cr = Math.max(cl, Math.min(cr, (int) Math.round(q.getMaxX()))); cb = Math.max(ct, Math.min(cb, (int) Math.round(q.getMaxY())));
        dirty = true;
        return cr > cl && cb > ct;
    }

    public boolean clipPath(Path p) { return clipDevice(m.createTransformedShape(p.p)); }

    private boolean clipDevice(Shape d) {
        Area a = new Area(d);
        if (clipShape != null) a.intersect(clipShape);
        clipShape = a; dirty = true;
        return !a.isEmpty();
    }

    /** True when nothing inside the current clip could be seen. */
    public boolean nothingVisible() { return cr <= cl || cb <= ct; }

    private Graphics2D g(Paint p) {
        Graphics2D g = s.g;
        if (dirty || s.owner != this) {
            g.setTransform(new AffineTransform());
            if (clipShape != null) { g.setClip(clipShape); g.clipRect(cl, ct, cr - cl, cb - ct); }
            else g.setClip(cl, ct, cr - cl, cb - ct);
            g.setTransform(m);
            dirty = false; s.owner = this;
        }
        s.aa(p.isAntiAlias());
        g.setComposite(comp(p.mode()));
        if (p.getShader() instanceof RadialGradient) g.setPaint(((RadialGradient) p.getShader()).paint);
        else g.setColor(p.awt());
        return g;
    }

    private static AlphaComposite comp(PorterDuff.Mode m) {
        switch (m) {
            case CLEAR: return AlphaComposite.Clear;
            case SRC: return AlphaComposite.Src;
            case DST_OUT: return AlphaComposite.DstOut;
            case SRC_IN: return AlphaComposite.SrcIn;
            default: return AlphaComposite.SrcOver;
        }
    }

    private void shape(Shape sh, Paint p) {
        if (nothingVisible()) return;
        Graphics2D g = g(p);
        Paint.Style st = p.getStyle();
        if (st == Paint.Style.FILL) { g.fill(sh); return; }
        BasicStroke bs = p.stroke(m);
        if (st == Paint.Style.STROKE) { g.fill(bs.createStrokedShape(sh)); return; }
        // Fill and stroke as one shape. The fill goes in twice so its winding always outweighs the stroke's inner edge.
        Path2D.Float u = new Path2D.Float(Path2D.WIND_NON_ZERO);
        u.append(bs.createStrokedShape(sh), false); u.append(sh, false); u.append(sh, false);
        g.fill(u);
    }

    // ------------------------------------------------------------------ drawing

    public void drawColor(int c) { drawColor(c, PorterDuff.Mode.SRC_OVER); }
    public void drawColor(int c, PorterDuff.Mode mode) {
        if (cl == 0 && ct == 0 && cr == s.w && cb == s.h) s.opaque = mode == PorterDuff.Mode.SRC_OVER ? s.opaque || c >>> 24 == 255 : mode == PorterDuff.Mode.SRC && c >>> 24 == 255;
        s.fill(cl, ct, cr, cb, c, mode);
    }

    public void drawRect(RectF r, Paint p) { drawRect(r.left, r.top, r.right, r.bottom, p); }
    public void drawRect(Rect r, Paint p) { drawRect(r.left, r.top, r.right, r.bottom, p); }

    public void drawRect(float l, float t, float r, float b, Paint p) {
        if (r < l) { float q = l; l = r; r = q; }
        if (b < t) { float q = t; t = b; b = q; }
        if (p.getStyle() == Paint.Style.FILL && p.getShader() == null && clipShape == null && straight()) {
            float kx = (float) m.getScaleX(), ky = (float) m.getScaleY(), tx = (float) m.getTranslateX(), ty = (float) m.getTranslateY();
            int x0 = (int) Math.floor(l * kx + tx + 0.5f), x1 = (int) Math.floor(r * kx + tx + 0.5f);
            int y0 = (int) Math.floor(t * ky + ty + 0.5f), y1 = (int) Math.floor(b * ky + ty + 0.5f);
            if (p.isAntiAlias()) { if (x1 == x0 && r > l) x1++; if (y1 == y0 && b > t) y1++; }   // a hairline must not vanish
            s.fill(Math.max(cl, x0), Math.max(ct, y0), Math.min(cr, x1), Math.min(cb, y1), p.getColor(), p.mode());
            return;
        }
        shape(new Rectangle2D.Float(l, t, r - l, b - t), p);
    }

    public void drawRoundRect(RectF r, float rx, float ry, Paint p) { drawRoundRect(r.left, r.top, r.right, r.bottom, rx, ry, p); }
    public void drawRoundRect(float l, float t, float r, float b, float rx, float ry, Paint p) {
        if (r <= l || b <= t) return;
        shape(new RoundRectangle2D.Float(l, t, r - l, b - t, Math.min(rx * 2, r - l), Math.min(ry * 2, b - t)), p);
    }

    public void drawCircle(float x, float y, float r, Paint p) { if (r > 0) oval(x - r, y - r, x + r, y + r, p); }
    public void drawOval(RectF r, Paint p) { oval(r.left, r.top, r.right, r.bottom, p); }
    public void drawOval(float l, float t, float r, float b, Paint p) { oval(l, t, r, b, p); }

    private void oval(float l, float t, float r, float b, Paint p) {
        if (r <= l || b <= t) return;
        if (!p.isAntiAlias() && p.getStyle() == Paint.Style.FILL && p.getShader() == null && clipShape == null && straight()) {
            float kx = (float) m.getScaleX(), ky = (float) m.getScaleY(), tx = (float) m.getTranslateX(), ty = (float) m.getTranslateY();
            float cx = (l + r) / 2f * kx + tx, cy = (t + b) / 2f * ky + ty, rx = (r - l) / 2f * kx, ry = (b - t) / 2f * ky;
            int y0 = Math.max(ct, (int) Math.floor(cy - ry + 0.5f)), y1 = Math.min(cb, (int) Math.floor(cy + ry + 0.5f));
            for (int y = y0; y < y1; y++) {
                float v = (y + 0.5f - cy) / ry, q = 1f - v * v;
                if (q <= 0) continue;
                float hw = rx * (float) Math.sqrt(q);
                s.fill(Math.max(cl, (int) Math.floor(cx - hw + 0.5f)), y, Math.min(cr, (int) Math.floor(cx + hw + 0.5f)), y + 1, p.getColor(), p.mode());
            }
            return;
        }
        shape(new Ellipse2D.Float(l, t, r - l, b - t), p);
    }

    public void drawArc(RectF r, float start, float sweep, boolean center, Paint p) {
        if (r.right <= r.left || r.bottom <= r.top) return;
        int type = center ? Arc2D.PIE : p.getStyle() == Paint.Style.STROKE ? Arc2D.OPEN : Arc2D.CHORD;
        shape(new Arc2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top, -start, -sweep, type), p);
    }

    public void drawLine(float x0, float y0, float x1, float y1, Paint p) {
        if (nothingVisible()) return;
        g(p).fill(p.stroke(m).createStrokedShape(new Line2D.Float(x0, y0, x1, y1)));
    }

    public void drawPath(Path path, Paint p) { shape(path.p, p); }

    public void drawText(String t, float x, float y, Paint p) {
        if (nothingVisible() || t.isEmpty()) return;
        if (p.getTextAlign() != Paint.Align.LEFT) { float w = p.measureText(t); x -= p.getTextAlign() == Paint.Align.CENTER ? w / 2f : w; }
        TextRuns.draw(g(p), t, x, y, p.font());
    }

    public void drawBitmap(Bitmap b, Rect src, RectF dst, Paint p) {
        bmp(b, src, dst.left, dst.top, dst.right, dst.bottom, p);
    }
    public void drawBitmap(Bitmap b, Rect src, Rect dst, Paint p) {
        bmp(b, src, dst.left, dst.top, dst.right, dst.bottom, p);
    }
    public void drawBitmap(Bitmap b, float x, float y, Paint p) { bmp(b, null, x, y, x + b.getWidth(), y + b.getHeight(), p); }

    private void bmp(Bitmap b, Rect src, float l, float t, float r, float bt, Paint p) {
        float kx = (float) m.getScaleX(), ky = (float) m.getScaleY(), tx = (float) m.getTranslateX(), ty = (float) m.getTranslateY();
        boolean tinted = p != null && p.getColorFilter() instanceof PorterDuffColorFilter;
        s.blit(b.s, src == null ? 0 : src.left, src == null ? 0 : src.top, src == null ? b.getWidth() : src.right, src == null ? b.getHeight() : src.bottom,
            l * kx + tx, t * ky + ty, r * kx + tx, bt * ky + ty, cl, ct, cr, cb,
            p != null && p.isFilterBitmap(), p == null ? 255 : p.getAlpha(), tinted ? ((PorterDuffColorFilter) p.getColorFilter()).color : 0, tinted,
            p == null ? PorterDuff.Mode.SRC_OVER : p.mode());
    }
}
