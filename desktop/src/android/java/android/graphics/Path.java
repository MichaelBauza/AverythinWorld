package android.graphics;

import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;

public class Path {
    public enum Direction { CW, CCW }
    public enum Op { DIFFERENCE, INTERSECT, UNION, XOR, REVERSE_DIFFERENCE }
    Path2D.Float p = new Path2D.Float(Path2D.WIND_NON_ZERO);

    private void begin() { if (p.getCurrentPoint() == null) p.moveTo(0, 0); }
    public void reset() { p.reset(); }
    public void rewind() { p.reset(); }
    public void moveTo(float x, float y) { p.moveTo(x, y); }
    public void lineTo(float x, float y) { begin(); p.lineTo(x, y); }
    public void quadTo(float a, float b, float x, float y) { begin(); p.quadTo(a, b, x, y); }
    public void cubicTo(float a, float b, float c, float d, float x, float y) { begin(); p.curveTo(a, b, c, d, x, y); }
    public void close() { if (p.getCurrentPoint() != null) p.closePath(); }
    public void addCircle(float x, float y, float r, Direction d) { p.append(new Ellipse2D.Float(x - r, y - r, r * 2, r * 2), false); }
    public void addOval(RectF r, Direction d) { p.append(new Ellipse2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top), false); }
    public void addRect(float l, float t, float r, float b, Direction d) { p.append(new Rectangle2D.Float(l, t, r - l, b - t), false); }

    public boolean op(Path o, Op op) { return op(this, o, op); }
    public boolean op(Path a, Path b, Op op) {
        Area x = new Area(a.p), y = new Area(b.p);
        switch (op) {
            case DIFFERENCE: x.subtract(y); break;
            case INTERSECT: x.intersect(y); break;
            case UNION: x.add(y); break;
            case XOR: x.exclusiveOr(y); break;
            default: y.subtract(x); x = y;
        }
        p = new Path2D.Float(x);
        return true;
    }
}
