package android.view;

import android.content.Context;

/** Pinching needs two fingers, so on a computer this never fires; the mouse wheel zooms instead. */
public class ScaleGestureDetector {
    public static class SimpleOnScaleGestureListener {
        public boolean onScaleBegin(ScaleGestureDetector d) { return true; }
        public boolean onScale(ScaleGestureDetector d) { return false; }
        public void onScaleEnd(ScaleGestureDetector d) {}
    }
    public ScaleGestureDetector(Context c, SimpleOnScaleGestureListener l) {}
    public boolean onTouchEvent(MotionEvent e) { return true; }
    public boolean isInProgress() { return false; }
    public float getFocusX() { return 0; }
    public float getFocusY() { return 0; }
    public float getScaleFactor() { return 1; }
}
