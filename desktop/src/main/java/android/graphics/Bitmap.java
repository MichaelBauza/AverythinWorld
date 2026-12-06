package android.graphics;

public class Bitmap {
    public enum Config { ARGB_8888 }
    final Surface s;
    private Bitmap(Surface s) { this.s = s; }
    public static Bitmap createBitmap(int w, int h, Config c) { return new Bitmap(new Surface(w, h)); }
    public int getWidth() { return s.w; }
    public int getHeight() { return s.h; }
    public void recycle() { s.dispose(); }
}
