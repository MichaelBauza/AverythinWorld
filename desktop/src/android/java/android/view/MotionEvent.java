package android.view;

public class MotionEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3, ACTION_POINTER_DOWN = 5, ACTION_SCROLL = 8, AXIS_VSCROLL = 9;
    final int action; float x, y; final float wheel; final long time;
    public MotionEvent(int action, float x, float y, float wheel) { this(action, x, y, wheel, android.os.SystemClock.uptimeMillis()); }
    private MotionEvent(int a, float x, float y, float w, long t) { action = a; this.x = x; this.y = y; wheel = w; time = t; }
    MotionEvent at(float dx, float dy) { return new MotionEvent(action, x + dx, y + dy, wheel, time); }
    MotionEvent as(int a) { return new MotionEvent(a, x, y, wheel, time); }
    public int getAction() { return action; }
    public int getActionMasked() { return action; }
    public int getPointerCount() { return 1; }
    public float getX() { return x; }
    public float getY() { return y; }
    public long getEventTime() { return time; }
    public float getAxisValue(int axis) { return axis == AXIS_VSCROLL ? wheel : 0f; }
}
