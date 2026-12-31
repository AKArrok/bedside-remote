using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Text.RegularExpressions;
using System.Threading;
using System.Windows.Forms;

[assembly: AssemblyTitle("Bedside Remote")]
[assembly: AssemblyProduct("Bedside Remote")]
[assembly: AssemblyVersion("0.11.3.0")]

internal static class Bedside {
    private const string Expected = "1.8 (build 795) stable";
    private const string BuildId = "100800795";

    // The Windows launcher reports 1.0.0.0. VERSION selects the active Roon build.
    internal static string RoonProblem(string localData) {
        string folder = Path.Combine(localData, @"Roon\Application");
        if (!File.Exists(Path.Combine(folder, "Roon.exe")))
            return "未在当前 Windows 用户的默认位置找到 Roon。";
        const string unreadable = "无法确认 Roon 版本。请检查安装是否完整。";
        try {
            var file = new FileInfo(Path.Combine(folder, "VERSION"));
            if (!file.Exists || file.Length > 4096) return unreadable;
            var lines = File.ReadAllLines(file.FullName);
            if (lines.Length < 3) return unreadable;
            string version = Regex.Replace(lines[1].Trim(), @"\s+", " ");
            if (!version.Equals(Expected, StringComparison.OrdinalIgnoreCase)) {
                if (!Regex.IsMatch(version, @"^\d+\.\d+[\w .()\-]{0,60}$")) return unreadable;
                return "检测到 Roon " + version + "，与适配版本不符。";
            }
            if (lines[0].Trim() != BuildId || !lines[2].Trim().Equals("stable", StringComparison.OrdinalIgnoreCase))
                return "Roon 的构建编号或发布通道与适配版本不符。";
            if (!File.Exists(Path.Combine(folder, BuildId, "RoonApp.dll")))
                return "未找到对应的 Roon 程序文件，请检查安装是否完整。";
            return null;
        } catch (IOException) { return unreadable; }
        catch (UnauthorizedAccessException) { return unreadable; }
    }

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
        return Launch(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), args);
    }

    internal static int Launch(string localData, string[] args) {
        bool check = args.Length == 1 && args[0] == "--check";
        try {
            string problem = RoonProblem(localData);
            if (problem != null) {
                if (!check) MessageBox.Show(problem + "\n\n需要 Windows 本机 Roon " + Expected +
                    "。\n请在 Roon 的「设置 → 关于」中核对 Core 版本。\n\n已取消本次安装或启动，原有数据保持不变。",
                    "Bedside · Roon 版本检查", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                return 2;
            }
            var home = Path.Combine(localData, "Bedside");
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
