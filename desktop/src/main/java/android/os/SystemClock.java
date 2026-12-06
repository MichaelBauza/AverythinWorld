package android.os; public class SystemClock { private static final long T0 = System.nanoTime(); public static long uptimeMillis() { return (System.nanoTime() - T0) / 1_000_000L + 10_000L; } }
