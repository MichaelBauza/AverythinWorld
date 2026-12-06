package android.util;

public class Log {
    public static String getStackTraceString(Throwable t) { java.io.StringWriter s = new java.io.StringWriter(); t.printStackTrace(new java.io.PrintWriter(s)); return s.toString(); }
}
