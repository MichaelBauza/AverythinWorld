package android.app;

import android.content.Context;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import java.util.ArrayList;

public class Activity extends Context {
    private final Window win = new Window();
    private FrameLayout screen;
    private final ArrayList<Dialog> dialogs = new ArrayList<>();
    public boolean finished;

    public Window getWindow() { return win; }
    /** Everything in the window: the game's own layout with any pop-ups above it. */
    public FrameLayout screen() { if (screen == null) screen = new FrameLayout(this); return screen; }
    public void setContentView(View v) { screen().addView(v, 0, new FrameLayout.LayoutParams(-1, -1)); }
    protected void onCreate(Bundle b) {}
    protected void onResume() {}
    protected void onPause() {}
    public void onBackPressed() { finish(); }
    public boolean onKeyDown(int code, KeyEvent e) { return false; }
    public boolean onKeyUp(int code, KeyEvent e) { return false; }
    public void finish() { finished = true; }

    public void create() { onCreate(null); }
    public void resume() { onResume(); }
    public void pause() { onPause(); }

    void pushDialog(Dialog d, View sheet) { dialogs.add(d); screen().addView(sheet, new FrameLayout.LayoutParams(-1, -1)); }
    void popDialog(Dialog d, View sheet) { dialogs.remove(d); screen().removeView(sheet); }
    public boolean hasDialog() { return !dialogs.isEmpty(); }
    /** Close the top pop-up if there is one. */
    public boolean closeDialog() { if (dialogs.isEmpty()) return false; dialogs.get(dialogs.size() - 1).dismiss(); return true; }
}
