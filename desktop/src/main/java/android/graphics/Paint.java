package android.graphics;

import java.awt.BasicStroke;
import java.awt.Font;
import java.awt.font.TextAttribute;
import java.awt.geom.AffineTransform;
import java.util.Map;

public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    public static final int FILTER_BITMAP_FLAG = 2;
    public enum Style { FILL, STROKE, FILL_AND_STROKE }
    public enum Cap { BUTT, ROUND, SQUARE }
    public enum Join { MITER, ROUND, BEVEL }
    public enum Align { LEFT, CENTER, RIGHT }

    private boolean aa, filter = true;
    private int color = 0xFF000000;
    private Style style = Style.FILL;
    private float strokeWidth, textSize = 12f, letterSpacing;
    private Cap cap = Cap.BUTT;
    private Join join = Join.MITER;
    private Align align = Align.LEFT;
    private Typeface face = Typeface.DEFAULT;
    private Shader shader;
    private Xfermode xfer;
    private ColorFilter cf;
    private java.awt.Color awt;
    private Font font;
    private BasicStroke stroke;

    public Paint() {}
    public Paint(int flags) { aa = (flags & ANTI_ALIAS_FLAG) != 0; filter = (flags & FILTER_BITMAP_FLAG) != 0; }

    public boolean isAntiAlias() { return aa; }
    public void setAntiAlias(boolean v) { aa = v; }
    public boolean isFilterBitmap() { return filter; }
    public void setFilterBitmap(boolean v) { filter = v; }
    public int getColor() { return color; }
    public void setColor(int c) { if (c != color) { color = c; awt = null; } }
    public int getAlpha() { return color >>> 24; }
    public void setAlpha(int a) { setColor((color & 0xFFFFFF) | (a << 24)); }
    public Style getStyle() { return style; }
    public void setStyle(Style s) { style = s; }
    public float getStrokeWidth() { return strokeWidth; }
    public void setStrokeWidth(float w) { if (w != strokeWidth) { strokeWidth = w; stroke = null; } }
    public Cap getStrokeCap() { return cap; }
    public void setStrokeCap(Cap c) { if (c != cap) { cap = c; stroke = null; } }
    public Join getStrokeJoin() { return join; }
    public void setStrokeJoin(Join j) { if (j != join) { join = j; stroke = null; } }
    public float getTextSize() { return textSize; }
    public void setTextSize(float s) { if (s != textSize) { textSize = s; font = null; } }
    public Align getTextAlign() { return align; }
    public void setTextAlign(Align a) { align = a; }
    public Typeface getTypeface() { return face; }
    public void setTypeface(Typeface t) { t = t == null ? Typeface.DEFAULT : t; if (t != face) { face = t; font = null; } }
    public float getLetterSpacing() { return letterSpacing; }
    public void setLetterSpacing(float v) { letterSpacing = v; font = null; }
    public Shader getShader() { return shader; }
    public void setShader(Shader s) { shader = s; }
    public Xfermode getXfermode() { return xfer; }
    public void setXfermode(Xfermode x) { xfer = x; }
    public ColorFilter getColorFilter() { return cf; }
    public void setColorFilter(ColorFilter f) { cf = f; }
    public float measureText(String t) { return TextRuns.width(t, font()); }
    public float ascent() { return -TextRuns.ascent(font()); }
    public float descent() { return TextRuns.descent(font()); }

    PorterDuff.Mode mode() { return xfer instanceof PorterDuffXfermode ? ((PorterDuffXfermode) xfer).mode : PorterDuff.Mode.SRC_OVER; }
    java.awt.Color awt() { if (awt == null) awt = new java.awt.Color(color, true); return awt; }

    public Font font() {
        if (font == null) {
            font = face.font.deriveFont(Math.max(1f, Math.round(textSize * 4f) / 4f));    // quarter-pixel steps keep the glyph cache small
            if (letterSpacing != 0f) font = font.deriveFont(Map.of(TextAttribute.TRACKING, letterSpacing));
        }
        return font;
    }

    BasicStroke stroke(AffineTransform m) {
        double k = Math.sqrt(Math.abs(m.getDeterminant()));
        float min = k > 0 ? (float) (1.0 / k) : 1f;     // never thinner than one device pixel
        if (strokeWidth < min) return make(min);
        if (stroke == null) stroke = make(strokeWidth);
        return stroke;
    }

    private BasicStroke make(float w) {
        return new BasicStroke(w, cap == Cap.ROUND ? BasicStroke.CAP_ROUND : cap == Cap.SQUARE ? BasicStroke.CAP_SQUARE : BasicStroke.CAP_BUTT,
            join == Join.ROUND ? BasicStroke.JOIN_ROUND : join == Join.BEVEL ? BasicStroke.JOIN_BEVEL : BasicStroke.JOIN_MITER, 4f);
    }
}
