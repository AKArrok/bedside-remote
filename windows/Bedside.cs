using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Text.RegularExpressions;
using System.Threading;
using System.Windows.Forms;

[assembly: AssemblyTitle("Bedside Remote")]
[assembly: AssemblyProduct("Bedside Remote")]
[assembly: AssemblyVersion("0.11.6.0")]

internal static class Bedside {
    private const string Expected = "1.8 (build 795) stable";
    private const string BuildId = "100800795";

    internal static string ApplicationFolder(string selected) {
        if (String.IsNullOrWhiteSpace(selected)) return null;
        selected = selected.Trim().Trim('"');
        if (!Regex.IsMatch(selected, @"^[A-Za-z]:[\\/]")) return null;
        try {
            var folder = Path.GetFullPath(selected);
            if (new DriveInfo(Path.GetPathRoot(folder)).DriveType == DriveType.Network) return null;
            if (File.Exists(Path.Combine(folder, "Roon.exe"))) return folder;
            var application = Path.Combine(folder, "Application");
            return File.Exists(Path.Combine(application, "Roon.exe")) ? application : null;
        } catch (ArgumentException) { return null; }
        catch (NotSupportedException) { return null; }
        catch (IOException) { return null; }
        catch (UnauthorizedAccessException) { return null; }
    }

    internal static string FindRoon(string localData, string savedPath) {
        var folder = Path.Combine(localData, @"Roon\Application");
        if (File.Exists(Path.Combine(folder, "Roon.exe"))) return folder;
        try {
            var saved = new FileInfo(savedPath);
            if (saved.Exists && saved.Length <= 4096)
                return ApplicationFolder(File.ReadAllText(savedPath));
        } catch (IOException) { }
        catch (UnauthorizedAccessException) { }
        return null;
    }

    [System.Runtime.InteropServices.DllImport("user32.dll")]
    private static extern bool SetProcessDPIAware();

    private static string ChooseRoon() {
        SetProcessDPIAware();
        var surface = Color.FromArgb(45, 41, 40);
        var peach = Color.FromArgb(255, 194, 146);
        using (var form = new Form()) {
            form.SuspendLayout();
            form.Text = "Bedside · 选择 Roon 安装目录";
            form.BackColor = Color.FromArgb(20, 18, 18);
            form.ForeColor = Color.WhiteSmoke;
            form.Font = new Font("Microsoft YaHei UI", 10);
            form.FormBorderStyle = FormBorderStyle.FixedDialog;
            form.StartPosition = FormStartPosition.CenterScreen;
            form.MaximizeBox = form.MinimizeBox = false;
            form.AutoScaleMode = AutoScaleMode.Dpi;
            form.AutoScaleDimensions = new SizeF(96, 96);
            form.ClientSize = new Size(490, 205);
            var title = new Label { Text = "选择 Roon 安装目录", AutoSize = true, Left = 22, Top = 19,
                                    Font = new Font(form.Font.FontFamily, 15, FontStyle.Bold) };
            var hint = new Label { Text = "默认位置未找到 Roon。请选择 Roon 或 Application 文件夹。",
                                   Left = 23, Top = 58, AutoSize = true, ForeColor = Color.Silver };
            var path = new TextBox { Left = 26, Top = 92, Width = 348, BackColor = surface,
                                     ForeColor = Color.White, BorderStyle = BorderStyle.FixedSingle };
            var browse = new Button { Text = "浏览…", Left = 383, Top = 89, Width = 80, Height = 31 };
            var cancel = new Button { Text = "取消", Left = 257, Top = 143, Width = 88, Height = 38,
                                      DialogResult = DialogResult.Cancel };
            var accept = new Button { Text = "检查版本", Left = 357, Top = 143, Width = 106, Height = 38 };
            foreach (var button in new [] {browse, cancel, accept}) {
                button.FlatStyle = FlatStyle.Flat;
                button.FlatAppearance.BorderSize = 0;
                button.BackColor = button == accept ? peach : surface;
            }
            accept.ForeColor = form.BackColor;
            form.Controls.AddRange(new Control[] {title, hint, path, browse, cancel, accept});
            form.CancelButton = cancel;
            form.AcceptButton = accept;
            browse.Click += delegate {
                using (var dialog = new FolderBrowserDialog()) {
                    dialog.Description = "选择 Roon 或包含 Roon.exe 的 Application 文件夹";
                    dialog.ShowNewFolderButton = false;
                    if (dialog.ShowDialog(form) == DialogResult.OK) path.Text = dialog.SelectedPath;
                }
            };
            string selected = null;
            accept.Click += delegate {
                selected = ApplicationFolder(path.Text);
                if (selected != null) form.DialogResult = DialogResult.OK;
                else {
                    hint.ForeColor = peach;
                    hint.Text = "此处未找到 Roon.exe，请重新选择本机的 Roon 安装目录。";
                    path.Focus();
                    path.SelectAll();
                }
            };
            form.ResumeLayout();
            return form.ShowDialog() == DialogResult.OK ? selected : null;
        }
    }

    // The Windows launcher reports 1.0.0.0. VERSION selects the active Roon build.
    internal static string RoonProblem(string folder) {
        if (!File.Exists(Path.Combine(folder, "Roon.exe")))
            return "未找到 Roon.exe，请检查安装位置。";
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
            var home = Path.Combine(localData, "Bedside");
            var data = Path.Combine(home, "data");
            var savedPath = Path.Combine(data, "roon-directory.txt");
            var folder = FindRoon(localData, savedPath);
            bool choosing = folder == null;
            if (choosing) {
                if (check) return 2;
                folder = ChooseRoon();
                if (folder == null) return 2;
            }
            string problem = RoonProblem(folder);
            if (problem != null) {
                if (!check) MessageBox.Show(problem + "\n\n需要 Windows 本机 Roon " + Expected +
                    "。\n请在 Roon 的「设置 → 关于」中核对 Core 版本。\n\n已取消本次安装或启动，原有数据保持不变。",
                    "Bedside · Roon 版本检查", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                return 2;
            }
            if (choosing) {
                Directory.CreateDirectory(data);
                File.WriteAllText(savedPath, folder);
            }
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
