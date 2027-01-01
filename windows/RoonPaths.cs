using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Drawing;
using System.Windows.Forms;
using System.Reflection;
using System.Text.RegularExpressions;
using Microsoft.Win32;

public static class RoonPaths {
    internal const string Expected = "1.8 (build 795) stable";
    private const string BuildId = "100800795";

    // The Windows launcher reports 1.0.0.0. VERSION selects the active Roon build.
    public static string RoonProblem(string folder) {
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

    private static string SavedPath(string localData) {
        return Path.Combine(localData, @"Bedside\data\roon-directory.txt");
    }

    public static string ForScript() {
        return Select(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                      false, Find, ChooseRoon);
    }

    internal static string Select(string localData, bool check, Func<string,string> locate, Func<string> choose) {
        string folder;
        try { folder = locate(localData); }
        catch (InvalidOperationException error) {
            if (!check) MessageBox.Show(error.Message, "Bedside", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            return null;
        }
        bool manual = folder == null;
        if (manual && !check) folder = choose();
        if (folder == null) return null;
        string problem = RoonProblem(folder);
        if (problem != null) {
            if (!check) MessageBox.Show(problem + "\n\n需要 Windows 本机 Roon " + Expected +
                "。\n请在 Roon 的「设置 → 关于」中核对 Core 版本。\n\n已取消本次安装或启动，原有数据保持不变。",
                "Bedside · Roon 版本检查", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            return null;
        }
        if (manual) {
            string path = SavedPath(localData);
            try {
                Directory.CreateDirectory(Path.GetDirectoryName(path));
                File.WriteAllText(path, folder);
            } catch (IOException) { }
            catch (UnauthorizedAccessException) { }
        }
        return folder;
    }

    public static string Find(string localData) {
        return Resolve(localData, SavedPath(localData), RunningFolder(), RegisteredFolders());
    }

    internal static string MergeRunning(string running, string folder) {
        if (folder == null)
            throw new InvalidOperationException("无法核对正在运行的 Roon。请退出 Roon 或检查权限后重试。");
        if (running != null && !running.Equals(folder, StringComparison.OrdinalIgnoreCase))
            throw new InvalidOperationException("检测到不同目录的 Roon 正在运行。请只保留要连接的版本。");
        return folder;
    }

    private static string RunningFolder() {
        string running = null;
        using (var current = Process.GetCurrentProcess()) {
            foreach (var process in Process.GetProcessesByName("Roon")) {
                using (process) {
                    string folder;
                    try {
                        if (process.SessionId != current.SessionId) continue;
                        folder = ExecutableFolder(process.MainModule.FileName);
                    } catch (System.ComponentModel.Win32Exception) { folder = null; }
                    catch (InvalidOperationException) { continue; } // exited during enumeration
                    running = MergeRunning(running, folder);
                }
            }
        }
        return running;
    }

    internal static string Resolve(string localData, string savedPath, string running = null,
                                   IEnumerable<string> candidates = null) {
        if (running != null) return MergeRunning(null, ApplicationFolder(running));
        string folder;
        if (savedPath != null) {
            try {
                var saved = new FileInfo(savedPath);
                if (saved.Exists && saved.Length <= 4096) {
                    folder = InstallFolder(File.ReadAllText(savedPath));
                    if (folder != null) return folder;
                }
            } catch (IOException) { }
            catch (UnauthorizedAccessException) { }
        }
        folder = ApplicationFolder(Path.Combine(localData, @"Roon\Application"));
        if (folder != null) return folder;
        if (candidates != null) {
            foreach (string candidate in candidates) {
                folder = ApplicationFolder(candidate);
                if (folder != null) return folder;
            }
        }
        return null;
    }

    internal static string ExecutableFolder(string value) {
        if (String.IsNullOrWhiteSpace(value)) return null;
        var file = value.Trim().Trim('"').Replace('/', '\\');
        if (!file.EndsWith(@"\Roon.exe", StringComparison.OrdinalIgnoreCase)) return null;
        var folder = file.Substring(0, file.Length - "Roon.exe".Length);
        if (!Regex.IsMatch(folder, @"^[A-Za-z]:\\")) return null;
        var app = ApplicationFolder(folder);
        return app != null && File.Exists(file) ? app : null;
    }

    internal static string InstallFolder(string value) {
        if (String.IsNullOrWhiteSpace(value)) return null;
        // Roon's uninstall entry can point one level below the launcher.
        var folder = value.Trim().Trim('"').TrimEnd('\\', '/');
        return ApplicationFolder(Regex.Replace(folder, @"[\\/]\d{7,12}$", ""));
    }

    private static string ReadPath(string key, string name) {
        try { return Registry.GetValue(key, name, null) as string; }
        catch (System.Security.SecurityException) { return null; }
        catch (UnauthorizedAccessException) { return null; }
        catch (IOException) { return null; }
    }

    internal static IEnumerable<string> RegisteredFolders() {
        foreach (string hive in new [] { @"HKEY_CURRENT_USER\Software", @"HKEY_LOCAL_MACHINE\Software",
                                         @"HKEY_LOCAL_MACHINE\Software\WOW6432Node" }) {
            string baseKey = hive + @"\Microsoft\Windows\CurrentVersion\";
            yield return ExecutableFolder(ReadPath(baseKey + @"App Paths\Roon.exe", ""));
            yield return InstallFolder(ReadPath(baseKey + @"Uninstall\Roon", "InstallLocation"));
        }
        foreach (var special in new [] { Environment.SpecialFolder.Programs, Environment.SpecialFolder.CommonPrograms,
                                         Environment.SpecialFolder.DesktopDirectory, Environment.SpecialFolder.CommonDesktopDirectory }) {
            string dir = Environment.GetFolderPath(special);
            if (String.IsNullOrEmpty(dir) || dir.StartsWith(@"\\")) continue;
            foreach (var file in new [] { "Roon.lnk", @"Roon\Roon.lnk" })
                yield return ShortcutFolder(Path.Combine(dir, file));
        }
    }

    internal static string ShortcutFolder(string file) {
        if (!File.Exists(file)) return null;
        try {
            var type = Type.GetTypeFromProgID("WScript.Shell");
            if (type == null) return null;
            var shell = Activator.CreateInstance(type);
            var link = type.InvokeMember("CreateShortcut", BindingFlags.InvokeMethod, null, shell, new object[]{ file });
            var target = link.GetType().InvokeMember("TargetPath", BindingFlags.GetProperty, null, link, null);
            return ExecutableFolder(target as string);
        } catch (System.Runtime.InteropServices.COMException) { return null; }
        catch (TargetInvocationException) { return null; }
        catch (MemberAccessException) { return null; }
        catch (System.Security.SecurityException) { return null; }
    }

    internal static string ApplicationFolder(string selected) {
        if (String.IsNullOrWhiteSpace(selected)) return null;
        selected = selected.Trim().Trim('"');
        if (!Regex.IsMatch(selected, @"^[A-Za-z]:[\\/]")) return null;
        try {
            var folder = new DirectoryInfo(selected).FullName;
            if (folder.Length > 3) folder = folder.TrimEnd(Path.DirectorySeparatorChar);
            var drive = new DriveInfo(Path.GetPathRoot(folder)).DriveType;
            if (drive != DriveType.Fixed && drive != DriveType.Removable) return null;
            if (File.Exists(Path.Combine(folder, "Roon.exe"))) return folder;
            var application = Path.Combine(folder, "Application");
            return File.Exists(Path.Combine(application, "Roon.exe")) ? application : null;
        } catch (ArgumentException) { return null; }
        catch (NotSupportedException) { return null; }
        catch (IOException) { return null; }
        catch (UnauthorizedAccessException) { return null; }
    }

    [System.Runtime.InteropServices.DllImport("user32.dll")]
    private static extern bool SetProcessDPIAware();

    internal static string ChooseRoon() {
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
            var hint = new Label { Text = "未能自动找到 Roon。请选择 Roon 或 Application 文件夹。",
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
                selected = InstallFolder(path.Text);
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

}
