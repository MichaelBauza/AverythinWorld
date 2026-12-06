package android.content;

import android.content.res.AssetManager;
import android.content.res.Resources;
import java.io.File;

public class Context {
    public static final int MODE_PRIVATE = 0;
    public static final String CLIPBOARD_SERVICE = "clipboard";
    /** Where saves and settings live; set once at start-up. */
    public static File dataDir = new File(".");
    private final Resources res = new Resources();
    private final AssetManager assets = new AssetManager();
    public Resources getResources() { return res; }
    public AssetManager getAssets() { return assets; }
    public File getFilesDir() { return dataDir; }
    public SharedPreferences getSharedPreferences(String name, int mode) { return new SharedPreferences(new File(dataDir, name + ".properties")); }
    public Object getSystemService(String name) { return CLIPBOARD_SERVICE.equals(name) ? new ClipboardManager() : null; }
}
