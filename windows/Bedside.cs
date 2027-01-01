using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Threading;
using System.Windows.Forms;

[assembly: AssemblyTitle("Bedside Remote")]
[assembly: AssemblyProduct("Bedside Remote")]
[assembly: AssemblyVersion("0.11.7.0")]

internal static class Bedside {
    // The build embeds a content ID. A new runtime never replaces a running one.
    private static string Install(string home) {
        var assembly = Assembly.GetExecutingAssembly();
        string id;
        using (var reader = new StreamReader(assembly.GetManifestResourceStream("id")))
            id = reader.ReadToEnd().Trim();
        string app = Path.Combine(home, "app", id);
        using (var gate = new Mutex(false, @"Local\BedsideInstall-" + id)) {
            try {
                try { gate.WaitOne(); } catch (AbandonedMutexException) { }
                if (!Directory.Exists(app)) {
                    string stage = app + "-" + Guid.NewGuid().ToString("N");
                    Directory.CreateDirectory(stage);
                    using (var stream = assembly.GetManifestResourceStream("bundle"))
                    using (var zip = new ZipArchive(stream, ZipArchiveMode.Read))
                        zip.ExtractToDirectory(stage);
                    Activate(stage, app);
                }
            } finally { gate.ReleaseMutex(); }
        }
        return app;
    }

    internal static void Activate(string stage, string app) {
        // A short-lived handle on an extracted file can block the directory rename.
        for (int attempt = 0; ; attempt++) {
            try {
                Directory.Move(stage, app);
                return;
            } catch (IOException error) {
                int code = error.HResult & 0xffff;
                if (attempt >= 5 || (code != 5 && code != 32 && code != 33)) throw;
                Thread.Sleep(80 << attempt);
            }
        }
    }

    [STAThread]
    private static int Main(string[] args) {
        return Launch(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), args, RoonPaths.Find);
    }

    internal static int Launch(string localData, string[] args, Func<string, string> locate) {
        bool check = args.Length == 1 && args[0] == "--check";
        try {
            var home = Path.Combine(localData, "Bedside");
            var data = Path.Combine(home, "data");
            var folder = RoonPaths.Select(localData, check, locate, RoonPaths.ChooseRoon);
            if (folder == null) return 2;
            var app = Install(home);
            var python = Path.Combine(app, "python");
            var cmd = new ProcessStartInfo(Path.Combine(python, "pythonw.exe"));
            cmd.UseShellExecute = false;
            cmd.WorkingDirectory = app;
            cmd.Arguments = check ? "-I -B check.py" :
                "-I -B Bedside.pyw " + (args.Length == 1 && args[0] == "--bluetooth" ? "127.0.0.1 --bluetooth" : "--auto");
            var env = cmd.EnvironmentVariables;
            foreach (string name in new [] {"NODE_OPTIONS","NODE_PATH","PYTHONPATH","PYTHONHOME"})
                env.Remove(name);
            env["BEDSIDE_PYTHON"] = Path.Combine(python, "python.exe");
            env["BEDSIDE_DATA_DIR"] = data;
            env["BEDSIDE_ROON_DIR"] = folder;
            env["TCL_LIBRARY"] = Path.Combine(python, @"tcl\tcl8.6");
            env["TK_LIBRARY"] = Path.Combine(python, @"tcl\tk8.6");
            using (var child = Process.Start(cmd)) {
                child.WaitForExit();
                if (child.ExitCode != 0 && !check)
                    throw new InvalidOperationException("无法打开配对窗口。请检查磁盘空间，或重新下载程序。");
                return child.ExitCode;
            }
        } catch (Exception error) {
            if (!check) MessageBox.Show(error.Message, "Bedside", MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }
}
