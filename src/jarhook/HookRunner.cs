// Chương trình hook dùng chung cho các mod vá server.jar.
// Dùng: <Mod>Patch.exe apply|revert|status "<thư mục game>"
// Vá bin32\ser\app\server.jar bằng Java runtime đi kèm game (nhúng sẵn: hook.jar + id.txt = id mod).
using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Security.Cryptography;

static class HookRunner
{
    static int Main(string[] a)
    {
        if (a.Length < 2) { Console.WriteLine("usage: apply|revert|status <game dir>"); return 2; }
        string cmd = a[0].ToLowerInvariant(), game = a[1].TrimEnd('\\', '/');
        string ser = Path.Combine(game, @"bin32\ser");
        string jar = Path.Combine(ser, @"app\server.jar");
        string java = Path.Combine(ser, @"runtime\bin\java.exe");
        string state = Path.Combine(game, ".modtool", ModId(), "hook");
        if (!File.Exists(jar) || !File.Exists(java)) { Console.WriteLine("Server files not found: " + jar); return 1; }
        try
        {
            string patcher = ExtractPatcher();
            if (cmd != "status")
            {
                // Chỉ cần tắt server khi thật sự phải sửa jar
                string st = Run(java, patcher, "status", jar, state).Item2;
                bool patched = st.Contains("applied") && !st.Contains("not applied");
                if ((cmd == "apply" && patched) || (cmd == "revert" && !patched)) { Console.WriteLine(st); return 0; }
                if (ServerRunning(ser)) { Console.WriteLine("Please close the game server (JFZRServer) first, then try again."); return 1; }
            }
            var r = Run(java, patcher, cmd, jar, state);
            Console.WriteLine(r.Item2);
            return r.Item1;
        }
        catch (Exception e) { Console.WriteLine(e.Message); return 1; }
    }

    static Tuple<int, string> Run(string java, string patcher, string cmd, string jar, string state)
    {
        var psi = new ProcessStartInfo(java, "-jar \"" + patcher + "\" " + cmd + " \"" + jar + "\" \"" + state + "\"")
        { UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true, RedirectStandardError = true };
        using (var p = Process.Start(psi))
        {
            string o = p.StandardOutput.ReadToEnd() + p.StandardError.ReadToEnd(); p.WaitForExit();
            return Tuple.Create(p.ExitCode, o.Trim());
        }
    }

    static string ModId()
    {
        using (var s = Assembly.GetExecutingAssembly().GetManifestResourceStream("id.txt"))
        using (var r = new StreamReader(s)) return r.ReadToEnd().Trim();
    }

    static string ExtractPatcher()
    {
        byte[] b;
        using (var s = Assembly.GetExecutingAssembly().GetManifestResourceStream("hook.jar"))
        using (var ms = new MemoryStream()) { s.CopyTo(ms); b = ms.ToArray(); }
        string h; using (var md5 = MD5.Create()) h = BitConverter.ToString(md5.ComputeHash(b)).Replace("-", "").Substring(0, 12);
        string f = Path.Combine(Path.GetTempPath(), "modtool_" + ModId() + "_" + h + ".jar");
        if (!File.Exists(f) || new FileInfo(f).Length != b.Length) File.WriteAllBytes(f, b);
        return f;
    }

    // Server đang chạy: JFZRServer.exe hoặc java.exe của runtime trong game
    static bool ServerRunning(string ser)
    {
        string root = Path.GetFullPath(ser).ToLowerInvariant() + "\\";
        foreach (var p in Process.GetProcessesByName("JFZRServer").Concat(Process.GetProcessesByName("java")).Concat(Process.GetProcessesByName("javaw")))
        {
            try { if (p.MainModule.FileName.ToLowerInvariant().StartsWith(root)) return true; }
            catch { if (p.ProcessName == "JFZRServer") return true; }   // không đọc được đường dẫn -> coi như đang chạy
        }
        return false;
    }
}
