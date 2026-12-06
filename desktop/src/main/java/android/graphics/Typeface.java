package android.graphics;

import android.content.res.AssetManager;
import java.awt.Font;
import java.io.InputStream;

public class Typeface {
    public static final int NORMAL = 0, BOLD = 1, ITALIC = 2, BOLD_ITALIC = 3;
    private static final String SANS = System.getProperty("os.name", "").startsWith("Windows") ? "Segoe UI" : Font.SANS_SERIF;
    public static final Typeface DEFAULT = new Typeface(new Font(SANS, Font.PLAIN, 12));
    public static final Typeface DEFAULT_BOLD = new Typeface(new Font(SANS, Font.BOLD, 12));
    public static final Typeface MONOSPACE = new Typeface(new Font(Font.MONOSPACED, Font.PLAIN, 12));
    final Font font;
    private Typeface(Font f) { font = f; }
    public static Typeface create(Typeface t, int style) { return new Typeface(t.font.deriveFont(style)); }
    public static Typeface createFromAsset(AssetManager a, String path) {
        try (InputStream in = a.open(path)) { return new Typeface(Font.createFont(Font.TRUETYPE_FONT, in)); }
        catch (Exception e) { throw new RuntimeException("Font asset not found: " + path, e); }
    }
}
