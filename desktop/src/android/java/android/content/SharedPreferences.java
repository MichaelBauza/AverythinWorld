package android.content;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Properties;

public class SharedPreferences {
    private final File file;
    private final Properties p = new Properties();
    SharedPreferences(File f) {
        file = f;
        if (f.exists()) try (FileInputStream in = new FileInputStream(f)) { p.load(in); } catch (IOException | IllegalArgumentException e) { /* start with defaults */ }
    }
    public boolean getBoolean(String k, boolean d) { String v = p.getProperty(k); return v == null ? d : Boolean.parseBoolean(v); }
    public String getString(String k, String d) { return p.getProperty(k, d); }
    public float getFloat(String k, float d) { try { return Float.parseFloat(p.getProperty(k)); } catch (RuntimeException e) { return d; } }
    public int getInt(String k, int d) { try { return Integer.parseInt(p.getProperty(k)); } catch (RuntimeException e) { return d; } }
    public Editor edit() { return new Editor(); }
    public class Editor {
        public Editor putBoolean(String k, boolean v) { p.setProperty(k, "" + v); return this; }
        public Editor putString(String k, String v) { if (v == null) p.remove(k); else p.setProperty(k, v); return this; }
        public Editor putFloat(String k, float v) { p.setProperty(k, "" + v); return this; }
        public Editor putInt(String k, int v) { p.setProperty(k, "" + v); return this; }
        public void apply() { try (FileOutputStream o = new FileOutputStream(file)) { p.store(o, null); } catch (IOException e) { /* settings are not worth a crash */ } }
    }
}
