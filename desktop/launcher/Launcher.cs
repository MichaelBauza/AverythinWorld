// The single AverythinWorld.exe. It carries the game and its Java runtime inside it, unpacks them once
// into %LOCALAPPDATA%\Averythin World, and starts the game. Saves live elsewhere (%APPDATA%\Averythin World).
// It then waits: if the game closes with code 77 it has fetched a newer exe, which takes this one's place.
using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Windows.Forms;

[assembly: AssemblyTitle("Averythin World")]
[assembly: AssemblyProduct("Averythin World")]
[assembly: AssemblyVersion("1.0.0.0")]

static class Launcher
{
    const int UpdateReady = 77;

    [STAThread]
    static int Main(string[] args)
    {
        try
        {
            string home = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Averythin World");
            string me = Assembly.GetExecutingAssembly().Location;
            string app;
            using (Mutex one = new Mutex(false, "AverythinWorldUnpack"))
            {
                try { one.WaitOne(); } catch (AbandonedMutexException) { }
                try { app = Unpack(home); } finally { one.ReleaseMutex(); }
            }
            ProcessStartInfo p = new ProcessStartInfo(Path.Combine(app, "AverythinWorld.exe"));
            p.UseShellExecute = false;
            p.WorkingDirectory = app;
            StringBuilder line = new StringBuilder();
            foreach (string a in args) line.Append('"').Append(a).Append("\" ");
            p.Arguments = line.ToString();
            p.EnvironmentVariables["AVERYTHIN_EXE"] = me;
            while (true)
            {
                int code;
                using (Process game = Process.Start(p))
                {
                    TidyUp(me);
                    game.WaitForExit();
                    code = game.ExitCode;
                }
                if (code != UpdateReady) return code;
                try { Swap(me); }
                catch (Exception e)
                {
                    MessageBox.Show("The new version could not be put in place, so the current one will open again.\n\n" + e.Message, "Averythin World", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    continue;
                }
                using (Process next = Process.Start(new ProcessStartInfo(me, p.Arguments) { UseShellExecute = false }))
                {
                    if (args.Length == 0) return 0;
                    next.WaitForExit();
                    return next.ExitCode;
                }
            }
        }
        catch (Exception e)
        {
            MessageBox.Show("Averythin World could not start.\n\n" + e.Message, "Averythin World", MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }

    /// Windows lets a running exe be renamed but not overwritten, so step aside and move the new one in.
    static void Swap(string me)
    {
        string old = me + ".old";
        if (File.Exists(old)) old = me + "." + Guid.NewGuid().ToString("N").Substring(0, 6) + ".old";
        File.Move(me, old);
        for (int i = 0; ; i++)
        {
            try { File.Move(me + ".new", me); return; }
            catch (Exception)
            {
                if (i < 40) { Thread.Sleep(250); continue; }      // a virus scanner may still be reading it
                File.Move(old, me);
                throw;
            }
        }
    }

    /// Remove what the last update left behind. The old launcher may need a moment to close.
    static void TidyUp(string me)
    {
        for (int i = 0; i < 20; i++)
        {
            bool left = false;
            foreach (string f in Directory.GetFiles(Path.GetDirectoryName(me), Path.GetFileName(me) + "*.old"))
                try { File.Delete(f); } catch (Exception) { left = true; }
            if (!left) return;
            Thread.Sleep(250);
        }
    }

    static string Unpack(string home)
    {
        string id;
        using (Stream s = Open()) using (SHA256 h = SHA256.Create()) id = BitConverter.ToString(h.ComputeHash(s), 0, 6).Replace("-", "").ToLowerInvariant();
        string app = Path.Combine(home, "app-" + id);
        if (Directory.Exists(app)) return app;

        Form note = new Form();
        note.FormBorderStyle = FormBorderStyle.None; note.StartPosition = FormStartPosition.CenterScreen;
        note.ClientSize = new Size(340, 90); note.BackColor = Color.FromArgb(38, 43, 68); note.TopMost = true;
        Label text = new Label();
        text.Text = "Setting up Averythin World..."; text.ForeColor = Color.White; text.Dock = DockStyle.Fill;
        text.TextAlign = ContentAlignment.MiddleCenter; text.Font = new Font("Segoe UI", 12f);
        note.Controls.Add(text); note.Show(); Application.DoEvents();
        try
        {
            Directory.CreateDirectory(home);
            // Unpack beside the final place and rename, so a half-finished copy is never used.
            string tmp = Path.Combine(home, "new-" + Guid.NewGuid().ToString("N").Substring(0, 8));
            using (Stream s = Open()) using (ZipArchive z = new ZipArchive(s)) z.ExtractToDirectory(tmp);
            for (int i = 0; ; i++)
            {
                try { Directory.Move(tmp, app); break; }
                catch (IOException) { if (i > 20) throw; Thread.Sleep(250); }              // a virus scanner may still be reading it
                catch (UnauthorizedAccessException) { if (i > 20) throw; Thread.Sleep(250); }
            }
            // Earlier versions are no longer needed. One that is still running simply stays until next time.
            foreach (string d in Directory.GetDirectories(home, "app-*"))
                if (d != app) try { File.Delete(Path.Combine(d, "AverythinWorld.exe")); Directory.Delete(d, true); } catch (Exception) { }
        }
        finally { note.Close(); }
        return app;
    }

    static Stream Open() { return Assembly.GetExecutingAssembly().GetManifestResourceStream("game.zip"); }
}
