using System;
using System.IO;

internal static class VersionTest {
    private const string Supported = "100800795\r\n1.8 (build 795) stable\r\nstable";

    private static void Reject(string root, string name) {
        if (Bedside.Launch(root, new [] {"--check"}) != 2 || Directory.Exists(Path.Combine(root, "Bedside")))
            throw new Exception(name + " should stop before extraction");
        Console.WriteLine("PASS reject " + name);
    }

    private static void Main() {
        string temp = Path.GetFullPath(Path.GetTempPath());
        string name = "Bedside-test-" + Guid.NewGuid().ToString("N");
        string root = Path.GetFullPath(Path.Combine(temp, name));
        if (Path.GetDirectoryName(root) != temp.TrimEnd(Path.DirectorySeparatorChar) ||
            Path.GetFileName(root) != name || Directory.Exists(root)) throw new Exception("Invalid test path");
        string folder = Path.Combine(root, @"Roon\Application");
        string marker = Path.Combine(folder, "VERSION");
        Directory.CreateDirectory(folder);
        try {
            Reject(root, "no Roon");
            File.WriteAllText(Path.Combine(folder, "Roon.exe"), "");
            Reject(root, "no VERSION");
            File.WriteAllText(marker, Supported);
            Reject(root, "missing RoonApp");
            Directory.CreateDirectory(Path.Combine(folder, "100800795"));
            File.WriteAllText(Path.Combine(folder, @"100800795\RoonApp.dll"), "");
            foreach (string text in new [] {Supported, Supported.ToUpperInvariant().Replace("\r\n","\n")+"\n"}) {
                File.WriteAllText(marker, text);
                if (Bedside.RoonProblem(folder) != null) throw new Exception("Supported version rejected");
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
            if (Bedside.Launch(root, new [] {"--check"}) != 2 || File.ReadAllText(saved) != "keep"
                || Directory.Exists(Path.Combine(root, @"Bedside\app"))) throw new Exception("Modified existing data");
            Console.WriteLine("PASS previously saved settings");
            string alternate = Path.Combine(root, "音乐 软件", "Roon");
            string custom = Path.Combine(alternate, "Application");
            Directory.CreateDirectory(Path.Combine(custom, "100800795"));
            File.WriteAllText(Path.Combine(custom, "Roon.exe"), "");
            File.WriteAllText(Path.Combine(custom, "VERSION"), Supported);
            File.WriteAllText(Path.Combine(custom, @"100800795\RoonApp.dll"), "");
            string config = Path.Combine(root, @"Bedside\data\roon-directory.txt");
            if (Bedside.ApplicationFolder(alternate) != custom ||
                Bedside.ApplicationFolder("\"" + custom + "\"") != custom ||
                Bedside.ApplicationFolder(root) != null || Bedside.ApplicationFolder("") != null ||
                Bedside.ApplicationFolder(@"\\server\share") != null)
                throw new Exception("Custom folder resolution failed");
            File.WriteAllText(config, custom);
            if (Bedside.FindRoon(root,config) != folder)
                throw new Exception("Existing default was overridden");
            string otherUser = Path.Combine(root, "new-user");
            if (Bedside.FindRoon(otherUser,config) != custom || Bedside.RoonProblem(custom) != null)
                throw new Exception("Saved build not selected");
            File.WriteAllText(Path.Combine(custom,"VERSION"), Supported.Replace("795","796"));
            if (Bedside.RoonProblem(Bedside.FindRoon(otherUser,config)) == null)
                throw new Exception("Saved build not rechecked");
            File.WriteAllText(config, Path.Combine(root, "missing"));
            if (Bedside.FindRoon(otherUser,config) != null)
                throw new Exception("Missing stored folder accepted");
            Console.WriteLine("PASS custom path, saved path, stale path, default priority, version recheck");
        } finally { Directory.Delete(root, true); }
    }
}
