using System;
using System.IO;
using System.Windows.Forms;

internal static class VersionTest {
    private const string Supported = "100800795\r\n1.8 (build 795) stable\r\nstable";

    private static void Reject(string root, string name) {
        if (Bedside.Launch(root, new [] {"--check"}, dir => RoonPaths.Resolve(dir, null)) != 2 || Directory.Exists(Path.Combine(root, "Bedside")))
            throw new Exception(name + " should stop before extraction");
        Console.WriteLine("PASS reject " + name);
    }

    private static void TestDialog(string root, string custom) {
        using (var timer = new Timer { Interval = 150 }) {
            int step = 0;
            timer.Tick += delegate {
                if (Application.OpenForms.Count == 0) return;
                Form form = Application.OpenForms[0];
                if (++step > 2) { form.Close(); return; }
                foreach (Control control in form.Controls)
                    if (control is TextBox) control.Text = step == 1 ? root : Path.GetDirectoryName(custom);
                form.AcceptButton.PerformClick();
            };
            timer.Start();
            string result = RoonPaths.Select(root, false, dir => null, RoonPaths.ChooseRoon);
            if (result != custom || step != 2) throw new Exception("Folder dialog fallback failed");
            Console.WriteLine("PASS actual folder dialog, invalid then valid");
        }
    }

    [STAThread]
    private static void Main(string[] args) {
        string temp = Path.GetFullPath(Path.GetTempPath());
        string name = "Bedside-test-" + Guid.NewGuid().ToString("N");
        string root = Path.GetFullPath(Path.Combine(temp, name));
        if (Path.GetDirectoryName(root) != temp.TrimEnd(Path.DirectorySeparatorChar) ||
            Path.GetFileName(root) != name || Directory.Exists(root)) throw new Exception("Invalid test path");
        string folder = Path.Combine(root, @"Roon\Application");
        string marker = Path.Combine(folder, "VERSION");
        Directory.CreateDirectory(folder);
        try {
            string stage = Path.Combine(root, "stage");
            string ready = Path.Combine(root, "ready");
            Directory.CreateDirectory(stage);
            using (var handle = File.Create(Path.Combine(stage, "runtime"))) {
                var release = new System.Threading.Thread(() => {
                    System.Threading.Thread.Sleep(120);
                    handle.Dispose();
                });
                release.Start();
                try { Bedside.Activate(stage, ready); }
                finally { release.Join(); }
            }
            if (!File.Exists(Path.Combine(ready, "runtime")) || Directory.Exists(stage))
                throw new Exception("Failed to activate extracted runtime");
            Console.WriteLine("PASS temporary file lock during activation");
            Reject(root, "no Roon");
            File.WriteAllText(Path.Combine(folder, "Roon.exe"), "");
            Reject(root, "no VERSION");
            File.WriteAllText(marker, Supported);
            Reject(root, "missing RoonApp");
            Directory.CreateDirectory(Path.Combine(folder, "100800795"));
            File.WriteAllText(Path.Combine(folder, @"100800795\RoonApp.dll"), "");
            foreach (string text in new [] {Supported, Supported.ToUpperInvariant().Replace("\r\n","\n")+"\n"}) {
                File.WriteAllText(marker, text);
                if (RoonPaths.RoonProblem(folder) != null) throw new Exception("Supported version rejected");
            }
            Console.WriteLine("PASS supported build, CRLF and LF");
            foreach (var item in new [] {
                Tuple.Create("other build with old folder", Supported.Replace("795","796")),
                Tuple.Create("other major", Supported.Replace("1.8","2.0")),
                Tuple.Create("build prefix", Supported.Replace("build 795","build 7950")),
                Tuple.Create("channel", Supported.Replace("stable","earlyaccess")),
                Tuple.Create("conflicting channel", Supported+"preview"),
                Tuple.Create("conflicting id", Supported.Replace("100800795","100800796")),
                Tuple.Create("truncated", "100800795\n1.8 (build 795) stable"),
                Tuple.Create("invalid", "a\nb\nc"),
                Tuple.Create("oversized", Supported+new string(' ',4096))}) {
                File.WriteAllText(marker, item.Item2);
                Reject(root, item.Item1);
            }
            string saved = Path.Combine(root, @"Bedside\data\startup.json");
            Directory.CreateDirectory(Path.GetDirectoryName(saved));
            File.WriteAllText(saved, "keep");
            if (Bedside.Launch(root, new [] {"--check"}, dir => RoonPaths.Resolve(dir, null)) != 2 || File.ReadAllText(saved) != "keep"
                || Directory.Exists(Path.Combine(root, @"Bedside\app"))) throw new Exception("Modified existing data");
            Console.WriteLine("PASS previously saved settings");
            string alternate = Path.Combine(root, "音乐 软件", "Roon");
            string custom = Path.Combine(alternate, "Application");
            Directory.CreateDirectory(Path.Combine(custom, "100800795"));
            File.WriteAllText(Path.Combine(custom, "Roon.exe"), "");
            File.WriteAllText(Path.Combine(custom, "VERSION"), Supported);
            File.WriteAllText(Path.Combine(custom, @"100800795\RoonApp.dll"), "");
            if (args.Length == 1 && args[0] == "--dialog")
                TestDialog(Path.Combine(root, "dialog"), custom);
            string config = Path.Combine(root, @"Bedside\data\roon-directory.txt");
            var registered = RoonPaths.InstallFolder(Path.Combine(custom, "100800795"));
            var exe = Path.Combine(custom, "Roon.exe");
            if (registered != custom || RoonPaths.InstallFolder(alternate) != custom ||
                RoonPaths.ExecutableFolder("\"" + exe + "\"") != custom ||
                RoonPaths.ExecutableFolder(exe + " --arg") != null ||
                RoonPaths.ExecutableFolder(Path.Combine(custom, "Other.exe")) != null ||
                RoonPaths.ExecutableFolder(@"\\host\share\Roon.exe") != null ||
                RoonPaths.Resolve(root, config, custom) != custom)
                throw new Exception("Running or registered install discovery failed");
            var isolated = Path.Combine(root, "empty");
            var candidates = new [] {null, Path.Combine(root, "missing"), registered};
            if (RoonPaths.Resolve(isolated, config, null, candidates) != custom ||
                RoonPaths.Resolve(isolated, config, null, new string[0]) != null ||
                RoonPaths.Resolve(root, config, null, candidates) != folder)
                throw new Exception("Unexpected installation fallback");
            Console.WriteLine("PASS running version priority, registry build directory, missing and untrusted paths");
            if (RoonPaths.ApplicationFolder(alternate) != custom ||
                RoonPaths.ApplicationFolder("\"" + custom + "\"") != custom ||
                RoonPaths.ApplicationFolder(root) != null || RoonPaths.ApplicationFolder("") != null ||
                RoonPaths.ApplicationFolder(@"\\server\share") != null)
                throw new Exception("Custom folder resolution failed");
            File.WriteAllText(config, custom);
            if (RoonPaths.Resolve(root,config) != custom || RoonPaths.Resolve(root,config,folder) != folder)
                throw new Exception("Running > verified choice > default priority");
            if (Bedside.Launch(root,new [] {"--check"}, dir => RoonPaths.Resolve(dir,config,folder)) != 2)
                throw new Exception("Incompatible running version bypassed");
            foreach (string second in new [] {null, custom}) {
                try {
                    RoonPaths.MergeRunning(folder, second);
                    throw new Exception("Ambiguous or unreadable running process accepted");
                } catch (InvalidOperationException) { }
            }
            if (RoonPaths.MergeRunning(custom, custom.ToUpperInvariant()) == null)
                throw new Exception("Duplicate process");
            using (File.Open(config, FileMode.Open, FileAccess.Read, FileShare.None)) {
                if (RoonPaths.Resolve(root,config) != folder)
                    throw new Exception("Locked cache blocked discovery");
            }
            using (File.Open(Path.Combine(custom,"VERSION"), FileMode.Open, FileAccess.Read, FileShare.None)) {
                if (RoonPaths.RoonProblem(custom) == null)
                    throw new Exception("Locked version accepted");
            }
            Console.WriteLine("PASS running conflicts, selected version, locked cache and VERSION");
            if (RoonPaths.Select(isolated,true,dir=>null,()=>{throw new Exception("interactive --check");}) != null ||
                RoonPaths.Select(isolated,false,dir=>null,()=>null) != null || Directory.Exists(isolated))
                throw new Exception("Cancellation changed user files");
            string manual = RoonPaths.Select(isolated,false,dir=>null,()=>RoonPaths.InstallFolder(Path.Combine(custom,"100800795")));
            if (manual != custom || RoonPaths.Resolve(isolated,Path.Combine(isolated,@"Bedside\data\roon-directory.txt")) != custom ||
                RoonPaths.Select(isolated,false,dir=>custom,()=>{throw new Exception("unexpected chooser");}) != custom)
                throw new Exception("Manual selection failed");
            Console.WriteLine("PASS manual fallback, cancellation, saved reuse and silent check");
            string otherUser = Path.Combine(root, "new-user");
            if (RoonPaths.Resolve(otherUser,config) != custom || RoonPaths.RoonProblem(custom) != null)
                throw new Exception("Saved build not selected");
            File.WriteAllText(Path.Combine(custom,"VERSION"), Supported.Replace("795","796"));
            if (RoonPaths.RoonProblem(RoonPaths.Resolve(otherUser,config)) == null)
                throw new Exception("Saved build not rechecked");
            File.WriteAllText(config, Path.Combine(root, "missing"));
            if (RoonPaths.Resolve(otherUser,config) != null)
                throw new Exception("Missing stored folder accepted");
            if (RoonPaths.Resolve(otherUser,config,null,candidates) != custom ||
                RoonPaths.Select(otherUser,true,dir=>RoonPaths.Resolve(dir,config,null,candidates),null) != null)
                throw new Exception("Stale path or candidate version check failed");
            Console.WriteLine("PASS custom path, stale path, registry fallback and version recheck");
        } finally { Directory.Delete(root, true); }
    }
}
