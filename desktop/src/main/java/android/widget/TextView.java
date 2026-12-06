package android.widget;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import java.util.ArrayList;

public class TextView extends View {
    private String text = "";
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int gravity = Gravity.TOP | Gravity.START, maxLines = Integer.MAX_VALUE, drawPad;
    private float spacingMul = 1f, spacingAdd;
    private TextUtils.TruncateAt cut;
    private Drawable icon;
    private ArrayList<String> lines = new ArrayList<>();
    private int wrapW = -1;

    public TextView(Context c) { super(c); p.setTextSize(14 * Resources.METRICS.density); }

    /** The game's wording is written for a touch screen. */
    private static String mouse(String s) {
        if (!s.contains("ap")) return s;
        return s.replaceAll("\\bTap\\b", "Click").replaceAll("\\btap\\b", "click");
    }

    public CharSequence getText() { return text; }
    public void setText(CharSequence t) { String s = t == null ? "" : mouse(t.toString()); if (!s.equals(text)) { text = s; changed(); } }
    private void changed() { wrapW = -1; requestLayout(); }
    public float getTextSize() { return p.getTextSize(); }
    public void setTextSize(float sp) { setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); }
    public void setTextSize(int unit, float v) { p.setTextSize(TypedValue.applyDimension(unit, v, Resources.METRICS)); changed(); }
    public void setTextColor(int c) { if (c != p.getColor()) { p.setColor(c); invalidate(); } }
    public Typeface getTypeface() { return p.getTypeface(); }
    public void setTypeface(Typeface t) { p.setTypeface(t); changed(); }
    public void setTypeface(Typeface t, int style) { setTypeface(Typeface.create(t == null ? Typeface.DEFAULT : t, style)); }
    public float getLetterSpacing() { return p.getLetterSpacing(); }
    public void setLetterSpacing(float v) { p.setLetterSpacing(v); changed(); }
    public int getGravity() { return gravity; }
    public void setGravity(int g) { if ((g & 7) == 0) g |= Gravity.START; if ((g & 112) == 0) g |= Gravity.TOP; gravity = g; invalidate(); }
    public int getMaxLines() { return maxLines; }
    public void setMaxLines(int n) { maxLines = n; changed(); }
    public void setSingleLine(boolean b) { setMaxLines(b ? 1 : Integer.MAX_VALUE); }
    public TextUtils.TruncateAt getEllipsize() { return cut; }
    public void setEllipsize(TextUtils.TruncateAt t) { cut = t; changed(); }
    public void setLineSpacing(float add, float mul) { spacingAdd = add; spacingMul = mul; changed(); }
    public int getMinWidth() { return getMinimumWidth(); }
    public void setMinWidth(int w) { setMinimumWidth(w); }
    public int getMinHeight() { return getMinimumHeight(); }
    public void setMinHeight(int h) { setMinimumHeight(h); }
    public int getCompoundDrawablePadding() { return drawPad; }
    public void setCompoundDrawablePadding(int d) { drawPad = d; changed(); }
    public void setCompoundDrawablesWithIntrinsicBounds(Drawable l, Drawable t, Drawable r, Drawable b) { icon = l; changed(); }

    private int iconW() { return icon == null ? 0 : icon.getIntrinsicWidth() + drawPad; }
    private float lineH() { return (float) Math.ceil(p.descent() - p.ascent()); }
    private float step() { return lineH() * spacingMul + spacingAdd; }

    private void wrap(int w) {
        if (w == wrapW) return;
        wrapW = w;
        lines = new ArrayList<>();
        for (String para : text.split("\n", -1)) {
            String rest = para;
            while (true) {
                if (p.measureText(rest) <= w + 0.5f) { lines.add(rest); break; }
                int fit = 0, brk = -1;
                // Whole words first; a word too long for the line is broken where it must be.
                for (int sp = rest.indexOf(' '); sp >= 0; sp = rest.indexOf(' ', sp + 1)) { if (p.measureText(rest.substring(0, sp)) <= w + 0.5f) brk = sp; else break; }
                if (brk > 0) { lines.add(rest.substring(0, brk)); rest = rest.substring(brk + 1); continue; }
                while (fit < rest.length() && p.measureText(rest.substring(0, fit + 1)) <= w + 0.5f) fit++;
                fit = Math.max(1, fit);
                if (fit >= rest.length()) { lines.add(rest); break; }
                lines.add(rest.substring(0, fit)); rest = rest.substring(fit);
            }
        }
        if (lines.size() > maxLines) {
            boolean dots = cut != null;
            String l = lines.get(maxLines - 1);
            if (dots) l = l + " " + lines.get(maxLines);
            while (lines.size() >= maxLines) lines.remove(lines.size() - 1);
            if (dots) { while (l.length() > 1 && p.measureText(l + "…") > w) l = l.substring(0, l.length() - 1); l = l.stripTrailing() + "…"; }
            lines.add(l);
        }
    }

    @Override protected void onMeasure(int w, int h) {
        int px = padL + padR + iconW();
        int avail = MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED ? 1 << 28 : Math.max(0, MeasureSpec.getSize(w) - px);
        wrap(avail);
        float tw = 0;
        for (String l : lines) tw = Math.max(tw, p.measureText(l));
        int th = (int) Math.ceil(lineH() + step() * (lines.size() - 1));
        if (icon != null) th = Math.max(th, icon.getIntrinsicHeight());
        int rw = resolveSize(Math.max(getMinimumWidth(), (int) Math.ceil(tw) + px), w);
        setMeasuredDimension(rw, resolveSize(Math.max(getMinimumHeight(), th + padT + padB), h));
    }

    @Override protected void onDraw(Canvas c) {
        int x0 = padL + iconW(), w = getWidth() - x0 - padR;
        float block = lineH() + step() * (lines.size() - 1);
        float y = padT + Gravity.offY(gravity, Math.round(getHeight() - padT - padB - block)) - p.ascent();
        if (icon != null) {
            int ih = icon.getIntrinsicHeight(), iy = padT + (getHeight() - padT - padB - ih) / 2;
            icon.setBounds(padL, iy, padL + icon.getIntrinsicWidth(), iy + ih); icon.draw(c);
        }
        for (String l : lines) {
            c.drawText(l, x0 + Gravity.offX(gravity, Math.round(w - p.measureText(l))), Math.round(y), p);
            y += step();
        }
    }
}
