package android.view;

import java.util.ArrayList;

public class Choreographer {
    public interface FrameCallback { void doFrame(long frameTimeNanos); }
    private static final Choreographer I = new Choreographer();
    private ArrayList<FrameCallback> next = new ArrayList<>();
    public static Choreographer getInstance() { return I; }
    public void postFrameCallback(FrameCallback c) { if (!next.contains(c)) next.add(c); }
    public void removeFrameCallback(FrameCallback c) { next.remove(c); }
    public void runFrame(long t) { ArrayList<FrameCallback> now = next; next = new ArrayList<>(); for (FrameCallback c : now) c.doFrame(t); }
}
