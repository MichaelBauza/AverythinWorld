package android.graphics;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Measures and draws text, borrowing symbols the pixel fonts lack (arrows, hearts, the thought bubble) from the system. */
public final class TextRuns {
    private static final FontRenderContext FRC = new FontRenderContext(new AffineTransform(), true, true);
    private static final String[] FALLBACK = {"Segoe UI Symbol", "Segoe UI Emoji", "Segoe UI", "DejaVu Sans", Font.DIALOG};

    private record Run(String text, Font font, float x) {}
    private record Line(List<Run> runs, float width) {}

    private static final Map<Font, LinkedHashMap<String, Line>> cache = new HashMap<>();
    private static Font[] spare;

    private static Font fallback(int cp, Font like) {
        if (spare == null) { spare = new Font[FALLBACK.length]; for (int i = 0; i < spare.length; i++) spare[i] = new Font(FALLBACK[i], Font.PLAIN, 12); }
        for (Font f : spare) if (f.canDisplay(cp)) return f.deriveFont(like.getSize2D());
        return like;
    }

    private static Line line(String t, Font f) {
        LinkedHashMap<String, Line> m = cache.get(f);
        if (m == null) {
            if (cache.size() > 160) cache.clear();    // zooming the map makes many sizes
            cache.put(f, m = new LinkedHashMap<>(64, 0.75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Line> e) { return size() > 3000; } });
        }
        Line l = m.get(t);
        if (l != null) return l;
        List<Run> runs = new ArrayList<>(1);
        float x = 0;
        int i = 0;
        while (i < t.length()) {
            int j = i; Font cur = null;
            while (j < t.length()) {
                int cp = t.codePointAt(j);
                Font want = cp < 128 || f.canDisplay(cp) ? f : fallback(cp, f);
                if (cur == null) cur = want; else if (!cur.equals(want)) break;
                j += Character.charCount(cp);
            }
            String part = t.substring(i, j);
            runs.add(new Run(part, cur, x));
            x += (float) cur.getStringBounds(part, FRC).getWidth();
            i = j;
        }
        l = new Line(runs, x);
        m.put(t, l);
        return l;
    }

    public static float width(String t, Font f) { return t.isEmpty() ? 0f : line(t, f).width; }

    public static void draw(Graphics2D g, String t, float x, float y, Font f) {
        for (Run r : line(t, f).runs) { g.setFont(r.font); g.drawString(r.text, x + r.x, y); }
    }

    /** Which font draws each symbol, or "MISSING": the build's self-test checks this on Windows. */
    public static String check(String symbols, Typeface t) {
        StringBuilder b = new StringBuilder();
        symbols.codePoints().forEach(cp -> {
            Font f = t.font.canDisplay(cp) ? t.font : fallback(cp, t.font);
            b.append(String.format("U+%04X %s%n", cp, f.canDisplay(cp) ? f.getFontName() : "MISSING"));
        });
        return b.toString();
    }

    public static float ascent(Font f) { return f.getLineMetrics("Ag", FRC).getAscent(); }
    public static float descent(Font f) { java.awt.font.LineMetrics m = f.getLineMetrics("Ag", FRC); return m.getDescent() + m.getLeading(); }
}
