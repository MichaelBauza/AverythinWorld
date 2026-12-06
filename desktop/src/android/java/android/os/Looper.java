package android.os;

import java.util.ArrayList;
import java.util.PriorityQueue;

/** The game thread's to-do list: input, timers and anything other threads hand over. */
public class Looper {
    private static final Looper MAIN = new Looper();
    public static Looper getMainLooper() { return MAIN; }
    private record Job(long at, long seq, Runnable r) implements Comparable<Job> {
        @Override public int compareTo(Job o) { return at != o.at ? Long.compare(at, o.at) : Long.compare(seq, o.seq); }
    }
    private final PriorityQueue<Job> jobs = new PriorityQueue<>();
    private long seq;
    public synchronized void add(Runnable r, long delay) { jobs.add(new Job(System.nanoTime() / 1_000_000L + delay, seq++, r)); }
    /** Run everything that is due now. */
    public void drain() {
        ArrayList<Runnable> due = new ArrayList<>();
        synchronized (this) { long now = System.nanoTime() / 1_000_000L; while (!jobs.isEmpty() && jobs.peek().at <= now) due.add(jobs.poll().r); }
        for (Runnable r : due) r.run();
    }
}
