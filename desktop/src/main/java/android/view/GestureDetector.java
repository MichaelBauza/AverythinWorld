package android.view;

import android.content.Context;

/** Click, drag and flick from a mouse. */
public class GestureDetector {
    public interface OnGestureListener {
        boolean onDown(MotionEvent e);
        boolean onSingleTapUp(MotionEvent e);
        boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy);
        boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy);
    }
    public static class SimpleOnGestureListener implements OnGestureListener {
        public boolean onDown(MotionEvent e) { return false; }
        public boolean onSingleTapUp(MotionEvent e) { return false; }
        public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) { return false; }
        public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) { return false; }
    }
    private final OnGestureListener l;
    private MotionEvent down, last;
    private boolean moved;
    private float vx, vy;
    public GestureDetector(Context c, OnGestureListener l) { this.l = l; }
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.action) {
            case MotionEvent.ACTION_DOWN: down = last = e; moved = false; vx = vy = 0; return l.onDown(e);
            case MotionEvent.ACTION_MOVE: {
                if (down == null) return false;
                if (!moved && Math.hypot(e.x - down.x, e.y - down.y) < View.slop()) return true;
                moved = true;
                float dt = Math.max(1, e.time - last.time) / 1000f;
                vx = vx * 0.6f + (e.x - last.x) / dt * 0.4f; vy = vy * 0.6f + (e.y - last.y) / dt * 0.4f;
                l.onScroll(down, e, last.x - e.x, last.y - e.y);
                last = e; return true;
            }
            case MotionEvent.ACTION_UP: {
                MotionEvent d = down; down = null;
                if (d == null) return false;
                if (!moved) return l.onSingleTapUp(e);
                if (e.time - last.time < 40 && Math.hypot(vx, vy) > 150) l.onFling(d, e, vx, vy);
                return true;
            }
            default: down = null; return true;
        }
    }
}
