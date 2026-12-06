package android.graphics;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.stream.IntStream;

/** A block of premultiplied ARGB pixels, with direct access for the hot drawing paths and a Graphics2D for the rest. */
public final class Surface {
    public final BufferedImage img;
    public final int[] px;
    public final int w, h;
    final Graphics2D g;
    Canvas owner;        // whose transform and clip are loaded into g
    int hintAA = -1;
    boolean opaque;      // last cleared to a solid colour, and nothing since can have made a hole in it

    public Surface(int w, int h) {
        this.w = Math.max(1, w); this.h = Math.max(1, h);
        img = new BufferedImage(this.w, this.h, BufferedImage.TYPE_INT_ARGB_PRE);
        px = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }

    public void dispose() { g.dispose(); }

    void aa(boolean on) {
        int v = on ? 1 : 0;
        if (v == hintAA) return;
        hintAA = v;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, on ? RenderingHints.VALUE_ANTIALIAS_ON : RenderingHints.VALUE_ANTIALIAS_OFF);
    }

    static int premul(int c) {
        int a = c >>> 24;
        if (a == 255) return c;
        if (a == 0) return 0;
        return (a << 24) | (d255(((c >> 16) & 255) * a) << 16) | (d255(((c >> 8) & 255) * a) << 8) | d255((c & 255) * a);
    }

    static int d255(int v) { v += 128; return (v + (v >> 8)) >> 8; }

    /** All four channels of a pixel times k/255. */
    static int mul(int d, int k) {
        int rb = (d & 0xFF00FF) * k; rb = ((rb + 0x800080 + ((rb >>> 8) & 0xFF00FF)) >>> 8) & 0xFF00FF;
        int ag = ((d >>> 8) & 0xFF00FF) * k; ag = (ag + 0x800080 + ((ag >>> 8) & 0xFF00FF)) & 0xFF00FF00;
        return rb | ag;
    }

    static int over(int s, int d) { return s + mul(d, 255 - (s >>> 24)); }

    /** Fill x0..x1, y0..y1 (already clipped) in the given mode; c is not premultiplied. */
    void fill(int x0, int y0, int x1, int y1, int c, PorterDuff.Mode mode) {
        if (x1 <= x0 || y1 <= y0) return;
        int a = c >>> 24;
        if (mode == PorterDuff.Mode.CLEAR || mode == PorterDuff.Mode.SRC || (mode == PorterDuff.Mode.SRC_OVER && a == 255)) {
            int v = mode == PorterDuff.Mode.CLEAR ? 0 : premul(c);
            for (int y = y0; y < y1; y++) Arrays.fill(px, y * w + x0, y * w + x1, v);
            return;
        }
        if (a == 0) return;
        int ia = 255 - a;
        int s = mode == PorterDuff.Mode.DST_OUT ? 0 : premul(c);
        for (int y = y0; y < y1; y++) for (int i = y * w + x0, e = y * w + x1; i < e; i++) px[i] = s + mul(px[i], ia);
    }

    static void rows(int y0, int y1, int width, java.util.function.IntConsumer row) {
        if ((long) (y1 - y0) * width > 150_000L) IntStream.range(y0, y1).parallel().forEach(row);
        else for (int y = y0; y < y1; y++) row.accept(y);
    }

    /** Scaled copy of a source rectangle into a (float) destination rectangle, clipped to cx0..cy1. */
    void blit(Surface s, float sl, float st, float sr, float sb, float dl, float dt, float dr, float db,
              int cx0, int cy0, int cx1, int cy1, boolean smooth, int alpha, int tint, boolean tinted, PorterDuff.Mode mode) {
        final int x0 = Math.max(cx0, Math.round(dl)), x1 = Math.min(cx1, Math.round(dr));
        final int y0 = Math.max(cy0, Math.round(dt)), y1 = Math.min(cy1, Math.round(db));
        if (x1 <= x0 || y1 <= y0 || alpha <= 0) return;
        final float kx = (sr - sl) / (dr - dl), ky = (sb - st) / (db - dt);
        final boolean bil = smooth && (Math.abs(kx - 1f) > 1e-4f || Math.abs(ky - 1f) > 1e-4f);
        final int minX = (int) sl, maxX = Math.min(s.w, (int) Math.ceil(sr)) - 1, minY = (int) st, maxY = Math.min(s.h, (int) Math.ceil(sb)) - 1;
        final int n = x1 - x0;
        final int[] xi = new int[n], xf = bil ? new int[n] : null;
        for (int i = 0; i < n; i++) {
            float u = sl + (x0 + i + 0.5f - dl) * kx;
            if (bil) { u -= 0.5f; int f = (int) Math.floor(u); xf[i] = (int) ((u - f) * 256f); if (f < minX) { f = minX; xf[i] = 0; } if (f >= maxX) { f = maxX; xf[i] = 0; } xi[i] = f; }
            else xi[i] = Math.max(minX, Math.min(maxX, (int) Math.floor(u)));
        }
        if (!bil && alpha == 255 && !tinted && mode == PorterDuff.Mode.SRC_OVER && s.opaque) {
            // The finished map blown up to the window: each art pixel covers several rows, so build one row and copy it.
            final int[] ys = new int[y1 - y0];
            for (int y = y0; y < y1; y++) ys[y - y0] = Math.max(minY, Math.min(maxY, (int) Math.floor(st + (y + 0.5f - dt) * ky)));
            for (int y = y0; y < y1; y++) {
                int o = y * w + x0;
                if (y > y0 && ys[y - y0] == ys[y - y0 - 1]) { System.arraycopy(px, o - w, px, o, n); continue; }
                int r = ys[y - y0] * s.w;
                for (int i = 0; i < n; i++) px[o + i] = s.px[r + xi[i]];
            }
            return;
        }
        if (bil && alpha == 255 && !tinted && mode == PorterDuff.Mode.SRC_OVER) {
            // The light map stretched over the world, in bands so several cores can share it.
            final int bands = n * (y1 - y0) > 60_000 ? Math.min(8, Runtime.getRuntime().availableProcessors()) : 1;
            final java.util.function.IntConsumer band = b -> smoothBand(s, x0, n, y0 + (y1 - y0) * b / bands, y0 + (y1 - y0) * (b + 1) / bands, xi, xf, st, dt, ky, minY, maxY);
            if (bands == 1) band.accept(0); else IntStream.range(0, bands).parallel().forEach(band);
            return;
        }
        final int tr = (tint >> 16) & 255, tg = (tint >> 8) & 255, tb = tint & 255, ta = tint >>> 24;
        final boolean plain = alpha == 255 && !tinted;
        rows(y0, y1, n, y -> {
            float v = st + (y + 0.5f - dt) * ky;
            int r0, r1 = 0, fy = 0;
            if (bil) {
                v -= 0.5f; int f = (int) Math.floor(v); fy = (int) ((v - f) * 256f);
                if (f < minY) { f = minY; fy = 0; } if (f >= maxY) { f = maxY; fy = 0; }
                r0 = f * s.w; r1 = fy == 0 ? r0 : r0 + s.w;
            } else r0 = Math.max(minY, Math.min(maxY, (int) Math.floor(v))) * s.w;
            int o = y * w + x0;
            for (int i = 0; i < n; i++, o++) {
                int c;
                if (bil) {
                    int a = r0 + xi[i], b = r1 + xi[i], fx = xf[i];
                    int p00 = s.px[a], p10 = s.px[b];
                    int p01 = fx == 0 ? p00 : s.px[a + 1], p11 = fx == 0 ? p10 : s.px[b + 1];
                    c = (p00 == p01 && p00 == p10 && p00 == p11) ? p00 : lerp(lerp(p00, p01, fx), lerp(p10, p11, fx), fy);
                } else c = s.px[r0 + xi[i]];
                if (!plain) {
                    if (tinted) { int q = d255(d255((c >>> 24) * ta) * alpha); c = (q << 24) | (d255(tr * q) << 16) | (d255(tg * q) << 8) | d255(tb * q); }
                    else c = mul(c, alpha);
                }
                int a = c >>> 24;
                if (a == 0 && mode != PorterDuff.Mode.SRC) continue;
                if (mode == PorterDuff.Mode.DST_OUT) px[o] = mul(px[o], 255 - a);
                else if (a == 255 || mode == PorterDuff.Mode.SRC) px[o] = c;
                else px[o] = c + mul(px[o], 255 - a);
            }
        });
    }

    /** Smooth scaling one source row at a time: a stretched row is used for every screen row that needs it. */
    private void smoothBand(Surface s, int x0, int n, int y0, int y1, int[] xi, int[] xf, float st, float dt, float ky, int minY, int maxY) {
        int[] ra = new int[n], rb = new int[n];
        int ia = -1, ib = -1;
        for (int y = y0; y < y1; y++) {
            float v = st + (y + 0.5f - dt) * ky - 0.5f;
            int f = (int) Math.floor(v), fy = (int) ((v - f) * 256f);
            if (f < minY) { f = minY; fy = 0; }
            if (f >= maxY) { f = maxY; fy = 0; }
            int g = fy == 0 ? f : f + 1;
            if (ia != f) { if (ib == f) { int[] t = ra; ra = rb; rb = t; ib = ia; } else stretch(s, f, xi, xf, n, ra); ia = f; }
            if (ib != g && g != f) { stretch(s, g, xi, xf, n, rb); ib = g; }
            int[] lo = g == f ? ra : rb;
            mix(ra, lo, fy, y * w + x0, n);
        }
    }

    private static void stretch(Surface s, int row, int[] xi, int[] xf, int n, int[] out) {
        int[] p = s.px; int r = row * s.w;
        for (int i = 0; i < n; i++) {
            int a = p[r + xi[i]], fx = xf[i];
            if (fx != 0) { int b = p[r + xi[i] + 1]; if (a != b) a = lerp(a, b, fx); }
            out[i] = a;
        }
    }

    private void mix(int[] a, int[] b, int fy, int o, int n) {
        int[] d = px;
        for (int i = 0; i < n; i++, o++) {
            int c = a[i], e = b[i];
            if (c != e) c = lerp(c, e, fy);
            if (c != 0) d[o] = c + mul(d[o], 255 - (c >>> 24));
        }
    }

    static int lerp(int a, int b, int f) {
        if (f == 0 || a == b) return a;
        int g = 256 - f;
        int rb = (((a & 0xFF00FF) * g + (b & 0xFF00FF) * f) >>> 8) & 0xFF00FF;
        int ag = (((a >>> 8) & 0xFF00FF) * g + ((b >>> 8) & 0xFF00FF) * f) & 0xFF00FF00;
        return rb | ag;
    }

    private int[] spanL, spanR;

    /** Note which part of each row holds anything, so laying this surface over another can skip the rest. */
    public void findSpans() {
        if (spanL == null) { spanL = new int[h]; spanR = new int[h]; }
        for (int y = 0; y < h; y++) {
            int a = y * w, b = a + w, i = a, j = b;
            while (i < b && px[i] == 0) i++;
            while (j > i && px[j - 1] == 0) j--;
            spanL[y] = i - a; spanR[y] = j - a;
        }
    }

    /** Lay a surface of the same size, whose spans are known, over this one. */
    public void overlay(Surface s) {
        final int[] a = s.px, d = px;
        for (int y = 0; y < h; y++) for (int i = y * w + s.spanL[y], e = y * w + s.spanR[y]; i < e; i++) {
            int c = a[i];
            if (c == 0) continue;
            int k = c >>> 24;
            d[i] = k == 255 ? c : c + mul(d[i], 255 - k);
        }
    }

    /** Lay another surface of the same size over this one. */
    public void composite(Surface s, int x0, int y0, int x1, int y1, int alpha) {
        blit(s, x0, y0, x1, y1, x0, y0, x1, y1, Math.max(0, x0), Math.max(0, y0), Math.min(w, x1), Math.min(h, y1), false, alpha, 0, false, PorterDuff.Mode.SRC_OVER);
    }
}
