package android.view;

import android.graphics.drawable.Drawable;

public class Window {
    public static final int FEATURE_NO_TITLE = 1;
    public int width = ViewGroup.LayoutParams.WRAP_CONTENT, height = ViewGroup.LayoutParams.WRAP_CONTENT;
    public float dim = 0.6f;
    public void setBackgroundDrawable(Drawable d) {}
    public void setLayout(int w, int h) { width = w; height = h; }
    public void setDimAmount(float d) { dim = d; }
    public int getStatusBarColor() { return 0; }
    public void setStatusBarColor(int c) {}
    public int getNavigationBarColor() { return 0; }
    public void setNavigationBarColor(int c) {}
}
