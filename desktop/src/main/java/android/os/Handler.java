package android.os;

public class Handler {
    private final Looper l;
    public Handler(Looper l) { this.l = l; }
    public boolean post(Runnable r) { l.add(r, 0); return true; }
    public boolean postDelayed(Runnable r, long ms) { l.add(r, ms); return true; }
}
