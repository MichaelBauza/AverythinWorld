package android.app;

import android.content.Context;
import android.content.DialogInterface;
import android.content.res.Resources;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;

/** A pop-up: a dimmed sheet over the whole window with the content in the middle. Clicking outside closes it. */
public class Dialog implements DialogInterface {
    private final Context ctx;
    private final Window win = new Window();
    private View content;
    private FrameLayout sheet;
    private boolean cancelable = true;
    private Runnable gone;
    private DialogInterface.OnDismissListener dismissListener;
    public Dialog(Context c) { ctx = c; }
    public boolean requestWindowFeature(int f) { return true; }
    public Window getWindow() { return win; }
    public void setOnDismissListener(DialogInterface.OnDismissListener l) { dismissListener = l; }
    public void setCancelable(boolean c) { cancelable = c; }
    /** Called once the pop-up has closed, however that happened. */
    public void onGone(Runnable r) { gone = r; }
    /** Esc, a right-click or a click outside. */
    void cancel() { if (cancelable) dismiss(); }
    public void setContentView(View v) { content = v; }
    public boolean isShowing() { return sheet != null; }
    public void show() {
        if (sheet != null) return;
        sheet = new FrameLayout(ctx);
        sheet.setBackgroundColor(((int) (win.dim * 255)) << 24);
        sheet.setOnClickListener(v -> cancel());
        sheet.addView(content, new FrameLayout.LayoutParams(win.width, win.height, Gravity.CENTER));
        ((Activity) ctx).pushDialog(this, sheet);
    }
    public void dismiss() {
        if (sheet == null) return;
        ((Activity) ctx).popDialog(this, sheet);
        sheet.removeAllViews(); sheet = null;
        if (gone != null) gone.run();
        if (dismissListener != null) dismissListener.onDismiss(this);
    }
}
