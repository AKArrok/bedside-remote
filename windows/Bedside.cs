using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Threading;
using System.Windows.Forms;

[assembly: AssemblyTitle("Bedside Remote")]
[assembly: AssemblyProduct("Bedside Remote")]
[assembly: AssemblyVersion("0.11.2.0")]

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
                    Directory.Move(stage, app);
                }
            } finally { gate.ReleaseMutex(); }
        }
        return app;
    }

    [STAThread]
    private static int Main(string[] args) {
        bool check = args.Length == 1 && args[0] == "--check";
        try {
            var home = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Bedside");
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
            env["BEDSIDE_DATA_DIR"] = Path.Combine(home, "data");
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
