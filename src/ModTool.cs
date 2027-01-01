// ModTool - công cụ cài mod cho jifeng (Kritika). Build: csc (C# 5, .NET 4.x)
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace ModTool
{
    // ---------- Màu sắc / tiện ích vẽ ----------
    static class Theme
    {
        public static readonly Color Bg = Color.FromArgb(238, 235, 252);
        public static readonly Color Panel = Color.FromArgb(250, 249, 255);
        public static readonly Color Card = Color.White;
        public static readonly Color CardSel = Color.FromArgb(236, 232, 255);
        public static readonly Color Border = Color.FromArgb(226, 222, 245);
        public static readonly Color BorderSel = Color.FromArgb(196, 186, 250);
        public static readonly Color Accent = Color.FromArgb(103, 80, 232);
        public static readonly Color AccentHover = Color.FromArgb(88, 66, 214);
        public static readonly Color AccentSoft = Color.FromArgb(230, 225, 255);
        public static readonly Color Text = Color.FromArgb(30, 28, 60);
        public static readonly Color TextSub = Color.FromArgb(88, 86, 112);
        public static readonly Color Off = Color.FromArgb(225, 224, 234);
        public static readonly Color OkBg = Color.FromArgb(228, 248, 236);
        public static readonly Color OkBorder = Color.FromArgb(168, 226, 188);
        public static readonly Color OkText = Color.FromArgb(22, 128, 54);
        public static readonly Color WarnBg = Color.FromArgb(255, 245, 225);
        public static readonly Color WarnBorder = Color.FromArgb(244, 206, 140);
        public static readonly Color WarnText = Color.FromArgb(170, 100, 0);
        public static readonly Color ErrBg = Color.FromArgb(254, 232, 232);
        public static readonly Color ErrBorder = Color.FromArgb(244, 176, 176);
        public static readonly Color ErrText = Color.FromArgb(190, 40, 40);

        public static string FontName = PickFont();
        static string PickFont()
        {
            using (var fc = new InstalledFontCollection())
                foreach (var n in new[] { "Segoe UI Variable Display", "Segoe UI" })
                    if (fc.Families.Any(f => f.Name == n)) return n;
            return "Microsoft Sans Serif";
        }
        public static float S = 1f;
        public static Font F(float size, FontStyle st = FontStyle.Regular) { return new Font(FontName, size * 96f / 72f, st, GraphicsUnit.Pixel); }
        public static Font FP(float size, FontStyle st = FontStyle.Regular) { return new Font(FontName, size, st, GraphicsUnit.Point); }
        public static int Sc(float v) { return (int)Math.Round(v * S); }
        public static void Begin(Graphics g, Control c, out float W, out float H) { Hq(g); g.ScaleTransform(S, S); W = c.Width / S; H = c.Height / S; }

        public static GraphicsPath Round(RectangleF r, float rad)
        {
            var p = new GraphicsPath(); float d = rad * 2;
            if (d > r.Height) d = r.Height; if (d > r.Width) d = r.Width;
            p.AddArc(r.X, r.Y, d, d, 180, 90);
            p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
            p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
            p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
            p.CloseFigure(); return p;
        }
        public static void Fill(Graphics g, RectangleF r, float rad, Color c) { using (var p = Round(r, rad)) using (var b = new SolidBrush(c)) g.FillPath(b, p); }
        public static void Stroke(Graphics g, RectangleF r, float rad, Color c, float w = 1.2f) { using (var p = Round(r, rad)) using (var pen = new Pen(c, w)) g.DrawPath(pen, p); }
        public static void Hq(Graphics g) { g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit; g.InterpolationMode = InterpolationMode.HighQualityBicubic; g.PixelOffsetMode = PixelOffsetMode.HighQuality; }
        public static void DrawImageRound(Graphics g, Image img, RectangleF r, float rad)
        {
            using (var p = Round(r, rad)) { var st = g.Save(); g.SetClip(p); g.DrawImage(img, r); g.Restore(st); }
        }
    }

    // ---------- Định nghĩa mod ----------
    class ModInfo
    {
        public string Id, Dir, Name = "", Desc = "", Tag = "Mod", DbTarget = "", GameMd5 = "", GameVersion = "", Version = "0", Hook = "", MinTool = "";
        public bool RemoteOnly; public string RemoteVersion = "", RemoteUrl = "", RemoteMd5 = ""; public long RemoteSize;
        public bool TooNew { get { return MinTool.Length > 0 && Updater.Newer(MinTool, Updater.ToolVersion); } }
        public bool NeedsDownload { get { return RemoteOnly || (RemoteUrl.Length > 0 && Updater.Newer(RemoteVersion, Version)); } }
        public int Order = 100;
        public Image Icon;
        public bool Selected = true;
        public Dictionary<string, string> Originals = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        public List<string> RequireFiles = new List<string>();

        public string FilesDir { get { return Path.Combine(Dir, "files"); } }

        public static ModInfo Load(string dir)
        {
            var ini = Path.Combine(dir, "mod.ini");
            if (!File.Exists(ini)) return null;
            var m = new ModInfo { Dir = dir, Id = Path.GetFileName(dir) };
            foreach (var raw in File.ReadAllLines(ini, Encoding.UTF8))
            {
                var l = raw.Trim(); if (l.Length == 0 || l.StartsWith("#") || l.StartsWith(";")) continue;
                int i = l.IndexOf('='); if (i < 0) continue;
                string k = l.Substring(0, i).Trim().ToLowerInvariant(), v = l.Substring(i + 1).Trim();
                switch (k)
                {
                    case "name": m.Name = v; break;
                    case "desc": m.Desc = v.Replace("\\n", "\n"); break;
                    case "tag": m.Tag = v; break;
                    case "version": m.Version = v; break;
                    case "order": int.TryParse(v, out m.Order); break;
                    case "db": m.DbTarget = v; break;
                    case "game_md5": m.GameMd5 = v.ToLowerInvariant(); break;
                    case "game_version": m.GameVersion = v; break;
                    case "require": m.RequireFiles.Add(v); break;
                    case "hook": m.Hook = v; break;          // exe trong thư mục mod, gọi: <hook> apply|revert|status "<game>"
                    case "min_tool": m.MinTool = v; break;
                    case "icon":
                        var ip = Path.Combine(dir, v);
                        if (File.Exists(ip)) using (var fs = File.OpenRead(ip)) m.Icon = new Bitmap(Image.FromStream(fs));
                        break;
                }
            }
            var orig = Path.Combine(dir, "originals.txt");
            if (File.Exists(orig))
                foreach (var l in File.ReadAllLines(orig, Encoding.UTF8))
                {
                    var p = l.Split('|'); if (p.Length == 2) m.Originals[p[0]] = p[1].ToLowerInvariant();
                }
            return m;
        }
    }

    // ---------- SQLite tối giản qua winsqlite3.dll (có sẵn trong Windows 10/11) ----------
    static class Sql
    {
        const string DLL = "winsqlite3.dll";
        [DllImport(DLL, CallingConvention = CallingConvention.StdCall)] static extern int sqlite3_open_v2(byte[] file, out IntPtr db, int flags, IntPtr vfs);
        [DllImport(DLL, CallingConvention = CallingConvention.StdCall)] static extern int sqlite3_close_v2(IntPtr db);
        [DllImport(DLL, CallingConvention = CallingConvention.StdCall)] static extern int sqlite3_exec(IntPtr db, byte[] sql, IntPtr cb, IntPtr arg, out IntPtr err);
        [DllImport(DLL, CallingConvention = CallingConvention.StdCall)] static extern void sqlite3_free(IntPtr p);
        [DllImport(DLL, CallingConvention = CallingConvention.StdCall)] static extern int sqlite3_busy_timeout(IntPtr db, int ms);
        [DllImport(DLL, CallingConvention = CallingConvention.StdCall)] static extern IntPtr sqlite3_errmsg(IntPtr db);

        static byte[] U8(string s) { var b = Encoding.UTF8.GetBytes(s); Array.Resize(ref b, b.Length + 1); return b; }
        static string FromU8(IntPtr p)
        {
            if (p == IntPtr.Zero) return ""; int n = 0; while (Marshal.ReadByte(p, n) != 0) n++;
            var b = new byte[n]; Marshal.Copy(p, b, 0, n); return Encoding.UTF8.GetString(b);
        }

        public static void ExecScript(string dbPath, string script)
        {
            IntPtr db;
            int rc = sqlite3_open_v2(U8(dbPath), out db, 0x02 /*READWRITE*/, IntPtr.Zero);
            if (rc != 0) { string e = FromU8(sqlite3_errmsg(db)); sqlite3_close_v2(db); throw new Exception("Cannot open database: " + e); }
            try
            {
                sqlite3_busy_timeout(db, 20000);
                IntPtr err;
                rc = sqlite3_exec(db, U8(script), IntPtr.Zero, IntPtr.Zero, out err);
                if (rc != 0)
                {
                    string e = err != IntPtr.Zero ? FromU8(err) : FromU8(sqlite3_errmsg(db));
                    if (err != IntPtr.Zero) sqlite3_free(err);
                    IntPtr e2; sqlite3_exec(db, U8("ROLLBACK;"), IntPtr.Zero, IntPtr.Zero, out e2);
                    throw new Exception("Database error: " + e);
                }
            }
            finally { sqlite3_close_v2(db); }
        }
    }

    // ---------- Cập nhật online (manifest.json trên GitHub) ----------
    static class Updater
    {
        public const string ToolVersion = "1.3.1";
        public const string DefaultManifest = "https://raw.githubusercontent.com/haidn1609/kritika-offline-tool/main/manifest.json";
        public static string ManifestUrl(string toolDir)
        {   // có thể ghi đè bằng update.ini (url=...) cạnh exe
            var f = Path.Combine(toolDir, "update.ini");
            if (File.Exists(f)) foreach (var l in File.ReadAllLines(f)) if (l.StartsWith("url=")) return l.Substring(4).Trim();
            return DefaultManifest;
        }
        public static bool Newer(string a, string b)
        {
            Version va, vb; if (!Version.TryParse(Norm(a), out va)) return false; if (!Version.TryParse(Norm(b), out vb)) return true;
            return va > vb;
        }
        static string Norm(string v) { v = (v ?? "").Trim().TrimStart('v', 'V'); if (v.Length == 0) v = "0"; if (!v.Contains(".")) v += ".0"; return v; }
        static void Tls() { try { System.Net.ServicePointManager.SecurityProtocol |= (System.Net.SecurityProtocolType)3072; } catch { } }
        public static Dictionary<string, object> FetchManifest(string url)
        {
            Tls();
            var req = (System.Net.HttpWebRequest)System.Net.WebRequest.Create(url + (url.Contains("?") ? "&" : "?") + "t=" + DateTime.UtcNow.Ticks);
            req.UserAgent = "ModTool/" + ToolVersion; req.Timeout = 15000;
            req.CachePolicy = new System.Net.Cache.RequestCachePolicy(System.Net.Cache.RequestCacheLevel.NoCacheNoStore);
            using (var resp = req.GetResponse()) using (var sr = new StreamReader(resp.GetResponseStream(), Encoding.UTF8))
                return (Dictionary<string, object>)new System.Web.Script.Serialization.JavaScriptSerializer().DeserializeObject(sr.ReadToEnd());
        }
        public static void Download(string url, string dest, string md5, Action<long, long> progress)
        {
            Tls();
            var req = (System.Net.HttpWebRequest)System.Net.WebRequest.Create(url);
            req.UserAgent = "ModTool/" + ToolVersion; req.Timeout = 30000; req.ReadWriteTimeout = 60000;
            string tmp = dest + ".part";
            using (var resp = req.GetResponse())
            using (var rs = resp.GetResponseStream())
            using (var fs = File.Create(tmp))
            {
                long total = resp.ContentLength, got = 0; var buf = new byte[81920]; int n; int tick = 0;
                while ((n = rs.Read(buf, 0, buf.Length)) > 0)
                {
                    fs.Write(buf, 0, n); got += n;
                    if (progress != null && (Environment.TickCount - tick > 150)) { tick = Environment.TickCount; progress(got, total); }
                }
                if (progress != null) progress(got, total);
            }
            if (!string.IsNullOrEmpty(md5) && Installer.Md5(tmp) != md5.ToLowerInvariant())
            { File.Delete(tmp); throw new Exception("Downloaded file is corrupted (MD5 mismatch). Please try again."); }
            if (File.Exists(dest)) File.Delete(dest);
            File.Move(tmp, dest);
        }
        public static string Str(Dictionary<string, object> d, string k) { object v; return d != null && d.TryGetValue(k, out v) && v != null ? Convert.ToString(v, System.Globalization.CultureInfo.InvariantCulture) : ""; }
        public static string Mb(long b) { return b < 1048576 ? Math.Max(1, (b + 512) / 1024) + " KB" : (b / 1048576.0).ToString("0.0") + " MB"; }

        // Tải và giải nén mod vào mods/<id>.new (chưa thay bản đang dùng)
        public static string FetchModPackage(string toolDir, ModInfo m, Action<string, int> progress)
        {
            string modsDir = Path.Combine(toolDir, "mods"); Directory.CreateDirectory(modsDir);
            string zip = Path.Combine(modsDir, m.Id + ".zip"), tmpDir = Path.Combine(modsDir, m.Id + ".new");
            Download(m.RemoteUrl, zip, m.RemoteMd5, (got, total) => progress("Downloading " + Mb(got) + (total > 0 ? " / " + Mb(total) : ""), total > 0 ? (int)(got * 60 / total) : 30));
            progress("Extracting...", 62);
            if (Directory.Exists(tmpDir)) Directory.Delete(tmpDir, true);
            System.IO.Compression.ZipFile.ExtractToDirectory(zip, tmpDir);
            File.Delete(zip);
            if (!File.Exists(Path.Combine(tmpDir, "mod.ini"))) { Directory.Delete(tmpDir, true); throw new Exception("Invalid mod package: " + m.Id); }
            return tmpDir;
        }
        // Thay mods/<id> bằng bản vừa tải
        public static ModInfo SwapModPackage(string toolDir, ModInfo m, string tmpDir)
        {
            string dst = Path.Combine(toolDir, "mods", m.Id);
            if (Directory.Exists(dst)) Directory.Delete(dst, true);
            Directory.Move(tmpDir, dst);
            try { var ic = Path.Combine(toolDir, "mods", ".cache", m.Id + ".png"); if (File.Exists(ic)) File.Delete(ic); } catch { }
            var nm = ModInfo.Load(dst);
            if (nm == null) throw new Exception("Invalid mod package: " + m.Id);
            nm.Selected = m.Selected;
            return nm;
        }
        public static ModInfo InstallModPackage(string toolDir, ModInfo m, Action<string, int> progress)
        {
            return SwapModPackage(toolDir, m, FetchModPackage(toolDir, m, progress));
        }

        // File phụ của tool (README...): manifest "files": [{path,url,md5}]
        public static List<Dictionary<string, object>> PendingFiles(string toolDir, Dictionary<string, object> manifest)
        {
            var res = new List<Dictionary<string, object>>(); object fl;
            if (manifest == null || !manifest.TryGetValue("files", out fl) || !(fl is object[])) return res;
            foreach (var o in (object[])fl)
            {
                var d = o as Dictionary<string, object>; if (d == null) continue;
                string rel = Str(d, "path").Replace('/', '\\');
                if (rel.Length == 0 || rel.Contains("..") || Path.IsPathRooted(rel)) continue;
                string f = Path.Combine(toolDir, rel);
                bool del = Str(d, "delete") == "True" || Str(d, "delete") == "true";
                if (del) { if (File.Exists(f)) res.Add(d); continue; }
                if (!File.Exists(f)) { res.Add(d); continue; }
                try { if (Installer.Md5(f) != Str(d, "md5").ToLowerInvariant()) res.Add(d); } catch { }
            }
            return res;
        }
        public static void SyncFile(string toolDir, Dictionary<string, object> d)
        {
            string f = Path.Combine(toolDir, Str(d, "path").Replace('/', '\\'));
            string del = Str(d, "delete");
            if (del == "True" || del == "true") { if (File.Exists(f)) File.Delete(f); return; }
            Directory.CreateDirectory(Path.GetDirectoryName(f));
            Download(Str(d, "url"), f, Str(d, "md5"), null);
        }
    }

    // ---------- Cài / gỡ mod ----------
    static class Installer
    {
        public static string StateDir(string game, ModInfo m) { return Path.Combine(game, ".modtool", m.Id); }
        public static bool IsApplied(string game, ModInfo m) { return File.Exists(Path.Combine(StateDir(game, m), "applied.txt")); }

        public static string Md5(string path)
        {
            using (var md5 = MD5.Create()) using (var fs = File.OpenRead(path))
                return BitConverter.ToString(md5.ComputeHash(fs)).Replace("-", "").ToLowerInvariant();
        }

        static IEnumerable<string> ModFiles(ModInfo m)
        {
            if (!Directory.Exists(m.FilesDir)) yield break;
            foreach (var f in Directory.GetFiles(m.FilesDir, "*", SearchOption.AllDirectories))
                yield return f.Substring(m.FilesDir.Length + 1);
        }
        public static int FileCount(ModInfo m) { return ModFiles(m).Count(); }

        // Các tiến trình đang chạy từ thư mục game (khoá file / DB)
        public static List<string> RunningFrom(string game)
        {
            var res = new List<string>(); string root = Path.GetFullPath(game).TrimEnd('\\') + "\\";
            foreach (var p in Process.GetProcesses())
            {
                try
                {
                    string fn = p.MainModule.FileName;
                    if (fn.StartsWith(root, StringComparison.OrdinalIgnoreCase) && p.Id != Process.GetCurrentProcess().Id)
                        res.Add(Path.GetFileName(fn));
                }
                catch { }
            }
            return res.Distinct().ToList();
        }

        // ---- Vá chuỗi trong file cấu hình (giữ nguyên cài đặt riêng của người dùng) ----
        class Patch { public List<string> Files = new List<string>(); public string Find = "", Repl = ""; }
        static List<Patch> LoadPatches(ModInfo m)
        {
            var res = new List<Patch>(); string pf = Path.Combine(m.Dir, "patches.txt");
            if (!File.Exists(pf)) return res;
            Patch cur = null; string mode = ""; var buf = new List<string>();
            Action flush = () => { if (cur == null) return; if (mode == "find") cur.Find = string.Join("\n", buf); else if (mode == "replace") cur.Repl = string.Join("\n", buf); buf.Clear(); };
            foreach (var raw in File.ReadAllLines(pf, Encoding.UTF8))
            {
                if (raw.StartsWith("@file ")) { flush(); cur = new Patch(); cur.Files.AddRange(raw.Substring(6).Split(';').Select(x => x.Trim()).Where(x => x.Length > 0)); mode = ""; }
                else if (raw == "@find") { flush(); mode = "find"; }
                else if (raw == "@replace") { flush(); mode = "replace"; }
                else if (raw == "@end") { flush(); if (cur != null && cur.Find.Length > 0) res.Add(cur); cur = null; mode = ""; }
                else if (mode.Length > 0) buf.Add(raw);
            }
            return res;
        }
        static Encoding Detect(byte[] b, out int bomLen)
        {
            bomLen = 0;
            if (b.Length >= 2 && b[0] == 0xFF && b[1] == 0xFE) { bomLen = 2; return new UnicodeEncoding(false, true); }
            if (b.Length >= 2 && b[0] == 0xFE && b[1] == 0xFF) { bomLen = 2; return new UnicodeEncoding(true, true); }
            if (b.Length >= 3 && b[0] == 0xEF && b[1] == 0xBB && b[2] == 0xBF) { bomLen = 3; return new UTF8Encoding(true); }
            try { new UTF8Encoding(false, true).GetString(b); return new UTF8Encoding(false); }
            catch { return Encoding.GetEncoding(936); }
        }
        static int ApplyPatches(string game, ModInfo m, bool forward, List<string> warn)
        {
            int n = 0;
            foreach (var pt in LoadPatches(m))
                foreach (var rel in pt.Files)
                {
                    string f = Path.Combine(game, rel); if (!File.Exists(f)) continue;
                    var bytes = File.ReadAllBytes(f); int bom; var enc = Detect(bytes, out bom);
                    string text = enc.GetString(bytes, bom, bytes.Length - bom);
                    string from = forward ? pt.Find : pt.Repl, to = forward ? pt.Repl : pt.Find;
                    bool done = false, already = false;
                    foreach (var nl in new[] { "\r\n", "\n" })
                    {
                        string a = from.Replace("\n", nl), b = to.Replace("\n", nl);
                        if (text.Contains(a)) { text = text.Replace(a, b); done = true; break; }
                        if (text.Contains(b)) already = true;
                    }
                    if (!done) { if (!already && warn != null) warn.Add(rel); continue; }
                    n++;
                    var pre = enc.GetPreamble(); var body = enc.GetBytes(text);
                    using (var fs = File.Create(f)) { if (bom > 0) fs.Write(pre, 0, pre.Length); fs.Write(body, 0, body.Length); }
                }
            return n;
        }

        public static void Apply(string game, ModInfo m, Action<string, int> progress)
        {
            string st = StateDir(game, m), bak = Path.Combine(st, "backup");
            Directory.CreateDirectory(bak);
            string createdList = Path.Combine(st, "created.txt");
            var created = new HashSet<string>(File.Exists(createdList) ? File.ReadAllLines(createdList, Encoding.UTF8) : new string[0], StringComparer.OrdinalIgnoreCase);
            var files = ModFiles(m).ToList(); int i = 0;
            foreach (var rel in files)
            {
                i++; if (i % 10 == 0 || i == files.Count) progress("Copying files " + i + "/" + files.Count, i * 80 / Math.Max(1, files.Count));
                string dst = Path.Combine(game, rel), b = Path.Combine(bak, rel);
                Directory.CreateDirectory(Path.GetDirectoryName(dst));
                if (File.Exists(dst)) { if (!File.Exists(b) && !created.Contains(rel)) { Directory.CreateDirectory(Path.GetDirectoryName(b)); File.Copy(dst, b); } }
                else created.Add(rel);
                File.Copy(Path.Combine(m.FilesDir, rel), dst, true);
            }
            File.WriteAllLines(createdList, created.ToArray(), Encoding.UTF8);
            progress("Patching config files...", 82);
            ApplyPatches(game, m, true, null);
            RunDb(game, m, "apply.sql", progress);
            // giữ lại bản sao để Roll Back đúng theo phiên bản đã cài, kể cả khi mod được cập nhật sau đó
            string pkg = Path.Combine(st, "pkg"); Directory.CreateDirectory(pkg);
            if (m.Hook.Length > 0) { progress("Patching...", 92); RunHook(game, m, "apply"); }
            foreach (var fn in new[] { "mod.ini", "patches.txt", "rollback.sql" })
            { var sf = Path.Combine(m.Dir, fn); if (File.Exists(sf)) File.Copy(sf, Path.Combine(pkg, fn), true); }
            foreach (var sf in Directory.GetFiles(m.Dir).Where(f => f.EndsWith(".exe", StringComparison.OrdinalIgnoreCase) || f.EndsWith(".dll", StringComparison.OrdinalIgnoreCase)))
                File.Copy(sf, Path.Combine(pkg, Path.GetFileName(sf)), true);   // để gỡ được kể cả khi mod đã bị xoá/cập nhật
            File.WriteAllText(Path.Combine(st, "applied.txt"), "version=" + m.Version + "\r\ndate=" + DateTime.Now.ToString("s") + "\r\n", Encoding.UTF8);
            progress("Done", 100);
        }

        public static string AppliedVersion(string game, ModInfo m)
        {
            var f = Path.Combine(StateDir(game, m), "applied.txt"); if (!File.Exists(f)) return null;
            foreach (var l in File.ReadAllLines(f, Encoding.UTF8)) if (l.StartsWith("version=")) return l.Substring(8).Trim();
            return "1.0.0";   // bản cài cũ (chưa ghi phiên bản)
        }

        public static void Rollback(string game, ModInfo m, Action<string, int> progress)
        {
            string st = StateDir(game, m), bak = Path.Combine(st, "backup");
            if (!Directory.Exists(st)) throw new Exception("This mod has not been applied to this game folder.");
            var snap = ModInfo.Load(Path.Combine(st, "pkg"));
            if (snap != null) { snap.Id = m.Id; m = snap; }   // dùng đúng gói của phiên bản đã cài
            if (m.Hook.Length > 0) { progress("Reverting patch...", 5); RunHook(game, m, "revert"); }
            RunDb(game, m, "rollback.sql", progress);
            ApplyPatches(game, m, false, null);
            string createdList = Path.Combine(st, "created.txt");
            if (File.Exists(createdList))
                foreach (var rel in File.ReadAllLines(createdList, Encoding.UTF8))
                { var f = Path.Combine(game, rel); if (File.Exists(f)) File.Delete(f); }
            if (Directory.Exists(bak))
            {
                var files = Directory.GetFiles(bak, "*", SearchOption.AllDirectories); int i = 0;
                foreach (var f in files)
                {
                    i++; if (i % 10 == 0 || i == files.Length) progress("Restoring files " + i + "/" + files.Length, 20 + i * 75 / Math.Max(1, files.Length));
                    string rel = f.Substring(bak.Length + 1);
                    File.Copy(f, Path.Combine(game, rel), true);
                }
            }
            Directory.Delete(st, true);
            progress("Done", 100);
        }

        // Chạy chương trình vá của mod: <hook> apply|revert|status "<game>"
        public static string RunHook(string game, ModInfo m, string cmd, bool throwOnError = true)
        {
            string exe = Path.Combine(m.Dir, m.Hook);
            if (!File.Exists(exe)) { if (throwOnError) throw new Exception("Patcher not found: " + m.Hook); return ""; }
            var psi = new ProcessStartInfo(exe, cmd + " \"" + game + "\"") { UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true, RedirectStandardError = true, WorkingDirectory = m.Dir };
            using (var pr = Process.Start(psi))
            {
                string o = pr.StandardOutput.ReadToEnd() + pr.StandardError.ReadToEnd(); pr.WaitForExit();
                if (pr.ExitCode != 0 && throwOnError) throw new Exception(m.Name + ": " + o.Trim());
                return o.Trim();
            }
        }
        // Các mod hook đang cài trong game: ưu tiên bản mod hiện có trong tool, nếu không có thì dùng bản sao pkg lúc cài
        static List<ModInfo> AppliedHookMods(string game, string toolDir)
        {
            var res = new List<ModInfo>(); string root = Path.Combine(game, ".modtool");
            if (!Directory.Exists(root)) return res;
            var local = LocalMods(toolDir);
            foreach (var st in Directory.GetDirectories(root))
            {
                if (!File.Exists(Path.Combine(st, "applied.txt"))) continue;
                string id = Path.GetFileName(st);
                var lm = local.FirstOrDefault(x => x.Id.Equals(id, StringComparison.OrdinalIgnoreCase) && x.Hook.Length > 0);
                var snap = ModInfo.Load(Path.Combine(st, "pkg"));
                if (snap != null) snap.Id = id;
                var m = lm ?? (snap != null && snap.Hook.Length > 0 ? snap : null);
                if (m != null) res.Add(m);
            }
            return res;
        }
        public static List<ModInfo> LocalMods(string toolDir)
        {
            var res = new List<ModInfo>(); string md = Path.Combine(toolDir, "mods");
            if (Directory.Exists(md))
                foreach (var d in Directory.GetDirectories(md)) { var nm = Path.GetFileName(d); if (nm.StartsWith(".") || nm.EndsWith(".new")) continue; var m = ModInfo.Load(d); if (m != null) res.Add(m); }
            return res;
        }
        // Bọc mọi thao tác cài/gỡ: gỡ tạm bản vá của các mod hook -> làm việc -> vá lại.
        // Nhờ vậy bản sao lưu của mod khác luôn là file sạch, gỡ theo thứ tự nào cũng không còn sót bản vá.
        public static void WithHooks(string game, string toolDir, Action work)
        {
            if (game == null) { work(); return; }
            foreach (var m in AppliedHookMods(game, toolDir)) RunHook(game, m, "revert");
            try { work(); }
            finally { foreach (var m in AppliedHookMods(game, toolDir)) try { RunHook(game, m, "apply"); } catch { } }
        }

        static void RunDb(string game, ModInfo m, string script, Action<string, int> progress)
        {
            string sqlFile = Path.Combine(m.Dir, script);
            if (m.DbTarget.Length == 0 || !File.Exists(sqlFile)) return;
            string db = Path.Combine(game, m.DbTarget);
            if (!File.Exists(db)) throw new Exception("Database not found: " + m.DbTarget);
            progress("Updating database (may take a minute)...", script == "apply.sql" ? 85 : 10);
            string srcDb = Path.Combine(m.Dir, "data.db"), src = srcDb.Replace("'", "''");
            string body = File.ReadAllText(sqlFile, Encoding.UTF8);
            string sql = File.Exists(srcDb) ? "ATTACH DATABASE '" + src + "' AS src;\nBEGIN;\n" + body + "\nCOMMIT;\nDETACH DATABASE src;" : "BEGIN;\n" + body + "\nCOMMIT;";
            Sql.ExecScript(db, sql);
        }
    }

    // ---------- Control: công tắc ----------
    class Toggle : Control
    {
        bool _on; float _anim;
        System.Windows.Forms.Timer _t = new System.Windows.Forms.Timer { Interval = 15 };
        public event EventHandler Changed;
        public bool On { get { return _on; } set { if (_on != value) { _on = value; _t.Start(); if (Changed != null) Changed(this, EventArgs.Empty); } } }
        public void SetSilent(bool v) { _on = v; _anim = v ? 1 : 0; Invalidate(); }
        public Toggle()
        {
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor | ControlStyles.ResizeRedraw, true);
            BackColor = Color.Transparent; Size = new Size(Theme.Sc(66), Theme.Sc(36)); Cursor = Cursors.Hand;
            _t.Tick += (s, e) => { float target = _on ? 1 : 0; _anim += (target - _anim) * 0.35f; if (Math.Abs(target - _anim) < 0.02f) { _anim = target; _t.Stop(); } Invalidate(); };
        }
        protected override void OnClick(EventArgs e) { if (Enabled) On = !On; base.OnClick(e); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; float W, H; Theme.Begin(g, this, out W, out H);
            var r = new RectangleF(1, 1, W - 3, H - 3);
            Color bg = Blend(Theme.Off, Theme.Accent, _anim);
            if (!Enabled) bg = Blend(bg, Color.White, 0.5f);
            Theme.Fill(g, r, r.Height / 2, bg);
            float d = r.Height - 8, x = r.X + 4 + (r.Width - d - 8) * _anim;
            using (var sh = new SolidBrush(Color.FromArgb(40, 0, 0, 0))) g.FillEllipse(sh, x, r.Y + 5, d, d);
            g.FillEllipse(Brushes.White, x, r.Y + 4, d, d);
        }
        static Color Blend(Color a, Color b, float t) { return Color.FromArgb((int)(a.R + (b.R - a.R) * t), (int)(a.G + (b.G - a.G) * t), (int)(a.B + (b.B - a.B) * t)); }
    }

    // ---------- Control: nút bo góc ----------
    class RButton : Control
    {
        public bool Primary = true; public string IconKind = ""; bool _hover, _down;
        public RButton()
        {
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor | ControlStyles.ResizeRedraw, true);
            BackColor = Color.Transparent; Cursor = Cursors.Hand; Font = Theme.F(13f, FontStyle.Bold);
        }
        protected override void OnMouseEnter(EventArgs e) { _hover = true; Invalidate(); base.OnMouseEnter(e); }
        protected override void OnMouseLeave(EventArgs e) { _hover = false; _down = false; Invalidate(); base.OnMouseLeave(e); }
        protected override void OnMouseDown(MouseEventArgs e) { _down = true; Invalidate(); base.OnMouseDown(e); }
        protected override void OnMouseUp(MouseEventArgs e) { _down = false; Invalidate(); base.OnMouseUp(e); }
        protected override void OnEnabledChanged(EventArgs e) { Invalidate(); base.OnEnabledChanged(e); }
        protected override void OnTextChanged(EventArgs e) { Invalidate(); base.OnTextChanged(e); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; float W, H; Theme.Begin(g, this, out W, out H);
            var r = new RectangleF(1, 1, W - 3, H - 3);
            Color bg, fg, bd = Color.Empty;
            if (Primary) { bg = _down ? Color.FromArgb(74, 54, 196) : _hover ? Theme.AccentHover : Theme.Accent; fg = Color.White; }
            else { bg = _hover ? Color.FromArgb(226, 220, 255) : Theme.AccentSoft; fg = Theme.Accent; bd = Theme.BorderSel; }
            if (!Enabled) { bg = Primary ? Color.FromArgb(180, 170, 235) : Color.FromArgb(240, 238, 248); fg = Primary ? Color.FromArgb(245, 243, 255) : Color.FromArgb(170, 165, 200); }
            Theme.Fill(g, r, 12, bg);
            if (bd != Color.Empty) Theme.Stroke(g, r, 12, bd, 1.6f);
            var sz = g.MeasureString(Text, Font);
            float iw = IconKind.Length > 0 ? 34 : 0;
            float x = (W - sz.Width - iw) / 2, cy = H / 2f;
            if (iw > 0) DrawIcon(g, IconKind, new RectangleF(x, cy - 12, 24, 24), fg);
            using (var b = new SolidBrush(fg)) g.DrawString(Text, Font, b, x + iw, cy - sz.Height / 2);
        }
        public static void DrawIcon(Graphics g, string kind, RectangleF r, Color c)
        {
            using (var b = new SolidBrush(c)) using (var p = new Pen(c, 2.6f) { StartCap = LineCap.Round, EndCap = LineCap.Round })
            {
                if (kind == "play") g.FillPolygon(b, new[] { new PointF(r.X + 4, r.Y + 1), new PointF(r.Right - 1, r.Y + r.Height / 2), new PointF(r.X + 4, r.Bottom - 1) });
                else if (kind == "undo")
                {
                    g.DrawArc(p, r.X + 2, r.Y + 2, r.Width - 4, r.Height - 4, -200, 290);
                    g.FillPolygon(b, new[] { new PointF(r.X - 1, r.Y + 4), new PointF(r.X + 8, r.Y + 4), new PointF(r.X + 3, r.Y + 12) });
                }
                else if (kind == "rocket")
                {
                    var st = g.Save(); g.TranslateTransform(r.X + r.Width / 2, r.Y + r.Height / 2); g.RotateTransform(45);
                    using (var body = new GraphicsPath())
                    {
                        body.AddBezier(0, -12, 7, -6, 6, 4, 4, 7); body.AddLine(4, 7, -4, 7); body.AddBezier(-4, 7, -6, 4, -7, -6, 0, -12);
                        g.FillPath(b, body);
                    }
                    g.FillPolygon(b, new[] { new PointF(-4, 2), new PointF(-9, 9), new PointF(-4, 7) });
                    g.FillPolygon(b, new[] { new PointF(4, 2), new PointF(9, 9), new PointF(4, 7) });
                    using (var hole = new SolidBrush(Theme.Accent)) g.FillEllipse(hole, -2.5f, -5, 5, 5);
                    g.FillPolygon(b, new[] { new PointF(-2.5f, 9), new PointF(2.5f, 9), new PointF(0, 13) });
                    g.Restore(st);
                }
                else if (kind == "folder")
                {
                    using (var fp = new GraphicsPath())
                    {
                        fp.AddLine(r.X, r.Y + 4, r.X + 8, r.Y + 4); fp.AddLine(r.X + 10, r.Y + 7, r.Right, r.Y + 7);
                        fp.AddLine(r.Right, r.Bottom - 2, r.X, r.Bottom - 2); fp.CloseFigure(); g.FillPath(b, fp);
                    }
                }
            }
        }
    }

    // ---------- Thẻ mod ----------
    class ModCard : Control
    {
        public ModInfo Mod; public Toggle Sw = new Toggle(); public bool Selected; public string Status = "", Status2 = "";
        public event EventHandler Picked;
        bool _hover;
        public ModCard(ModInfo m)
        {
            Mod = m;
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.ResizeRedraw | ControlStyles.SupportsTransparentBackColor, true);
            BackColor = Color.Transparent; Cursor = Cursors.Hand; Height = Theme.Sc(138);
            Controls.Add(Sw); Sw.SetSilent(m.Selected);
            Sw.Changed += (s, e) => { Mod.Selected = Sw.On; };
        }
        protected override void OnResize(EventArgs e) { Sw.Location = new Point(Width - Sw.Width - Theme.Sc(26), Theme.Sc(28)); base.OnResize(e); }
        protected override void OnMouseEnter(EventArgs e) { _hover = true; Invalidate(); base.OnMouseEnter(e); }
        protected override void OnMouseLeave(EventArgs e) { _hover = false; Invalidate(); base.OnMouseLeave(e); }
        protected override void OnClick(EventArgs e) { if (Picked != null) Picked(this, e); base.OnClick(e); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; float W, H; Theme.Begin(g, this, out W, out H);
            var r = new RectangleF(1, 1, W - 3, H - 3);
            Theme.Fill(g, r, 14, Selected ? Theme.CardSel : _hover ? Color.FromArgb(247, 245, 255) : Theme.Card);
            Theme.Stroke(g, r, 14, Selected ? Theme.BorderSel : Theme.Border, Selected ? 1.8f : 1.2f);
            var ir = new RectangleF(20, 16, 110, 106);
            MainForm.DrawModIcon(g, Mod, ir, 18);
            float x = ir.Right + 26;
            using (var tb = new SolidBrush(Theme.Text)) g.DrawString(Mod.Name, Theme.F(14.5f, FontStyle.Bold), tb, x, 20);
            using (var sb = new SolidBrush(Theme.TextSub)) using (var sf = new StringFormat { Trimming = StringTrimming.EllipsisCharacter, FormatFlags = StringFormatFlags.NoWrap }) g.DrawString(Mod.Desc.Split('\n')[0], Theme.F(11.5f), sb, new RectangleF(x, 54, W - x - 110, 26), sf);
            float cx = MainForm.DrawChip(g, Mod.Tag, x, 88, Theme.F(9.5f, FontStyle.Bold));
            if (Status.Length > 0) cx = MainForm.DrawChip(g, Status, cx + 8, 88, Theme.F(9.5f, FontStyle.Bold), Theme.OkBg, Theme.OkText);
            if (Status2.Length > 0) MainForm.DrawChip(g, Status2, cx + 8, 88, Theme.F(9.5f, FontStyle.Bold), Theme.WarnBg, Theme.WarnText);
        }
    }

    // ---------- Cửa sổ chính ----------
    class MainForm : Form
    {
        List<ModInfo> mods = new List<ModInfo>();
        List<ModCard> cards = new List<ModCard>();
        ModInfo current;
        Panel left, right, listHost;
        TextBox folderBox;
        RButton rollBtn, startBtn, browseBtn; ProgressView progress;
        Control detail, statusBox;
        string statusTitle = "", statusSub = ""; int statusKind = 0; // 0 none,1 ok,2 warn,3 err,4 busy
        int busyPct = -1; string progTitle = "", progMsg = "";
        string toolDir = Path.GetDirectoryName(Application.ExecutablePath);
        string settingsFile;
        Dictionary<string, object> manifest;
        string toolNewVer = "", toolNewUrl = "", toolNewMd5 = "", toolNotes = "";
        List<ModInfo> removedMods = new List<ModInfo>();
        List<Dictionary<string, object>> pendingFiles = new List<Dictionary<string, object>>();
        UpdateBanner banner;

        public MainForm()
        {
            Text = "Mod Tool v" + Updater.ToolVersion; Font = Theme.F(10f); BackColor = Theme.Bg;
            ClientSize = new Size(Theme.Sc(1180), Theme.Sc(790)); MinimumSize = new Size(Theme.Sc(1000), Theme.Sc(790)); StartPosition = FormStartPosition.CenterScreen;
            DoubleBuffered = true;
            try { Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath); } catch { }
            settingsFile = Path.Combine(toolDir, "settings.ini");
            LoadMods(); LoadToggles();
            BuildUi();
            LoadSettings();
            if (cards.Count > 0) Pick(cards[0]);
            Verify();
            try { var old = Path.Combine(toolDir, "ModTool.old.exe"); if (File.Exists(old)) File.Delete(old); } catch { }
            CheckOnline();
        }

        // ---- online ----
        void CheckOnline()
        {
            string url = Updater.ManifestUrl(toolDir);
            var th = new Thread(() =>
            {
                Dictionary<string, object> mf = null;
                try { mf = Updater.FetchManifest(url); } catch { }
                if (mf != null) try { BeginInvoke((Action)(() => { manifest = mf; ApplyManifest(); })); } catch { }
            });
            th.IsBackground = true; th.Start();
        }

        void ApplyManifest()
        {
            if (manifest == null) return;
            object t; toolNewVer = "";
            if (manifest.TryGetValue("tool", out t) && t is Dictionary<string, object>)
            {
                var td = (Dictionary<string, object>)t;
                if (Updater.Newer(Updater.Str(td, "version"), Updater.ToolVersion))
                { toolNewVer = Updater.Str(td, "version"); toolNewUrl = Updater.Str(td, "url"); toolNewMd5 = Updater.Str(td, "md5"); toolNotes = Updater.Str(td, "notes"); }
            }
            removedMods.Clear(); object rl;
            if (manifest.TryGetValue("removed", out rl) && rl is object[])
                foreach (var o in (object[])rl)
                {
                    string id = Convert.ToString(o); var m = mods.FirstOrDefault(x => x.Id.Equals(id, StringComparison.OrdinalIgnoreCase));
                    if (m != null && !m.RemoteOnly) removedMods.Add(m);
                }
            pendingFiles = Updater.PendingFiles(toolDir, manifest);
            object ml;
            if (manifest.TryGetValue("mods", out ml) && ml is object[])
                foreach (var o in (object[])ml)
                {
                    var d = o as Dictionary<string, object>; if (d == null) continue;
                    string id = Updater.Str(d, "id"); if (id.Length == 0) continue;
                    var m = mods.FirstOrDefault(x => x.Id.Equals(id, StringComparison.OrdinalIgnoreCase));
                    if (removedMods.Contains(m)) continue;
                    if (m == null)
                    {
                        m = new ModInfo { Id = id, Dir = Path.Combine(toolDir, "mods", id), RemoteOnly = true, Selected = savedOn != null && savedOn.Contains(id) };
                        m.Name = Updater.Str(d, "name"); m.Desc = Updater.Str(d, "desc"); m.Tag = Updater.Str(d, "tag"); if (m.Tag.Length == 0) m.Tag = "Mod";
                        int.TryParse(Updater.Str(d, "order"), out m.Order);
                        mods.Add(m); LoadRemoteIcon(m, Updater.Str(d, "icon"));
                    }
                    m.RemoteVersion = Updater.Str(d, "version"); m.RemoteUrl = Updater.Str(d, "url"); m.RemoteMd5 = Updater.Str(d, "md5");
                    if (m.RemoteOnly) m.MinTool = Updater.Str(d, "min_tool");
                    long.TryParse(Updater.Str(d, "size"), out m.RemoteSize);
                }
            mods = mods.OrderBy(x => x.Order).ThenBy(x => x.Name).ToList();
            RebuildCards();
        }

        void LoadRemoteIcon(ModInfo m, string url)
        {
            if (url.Length == 0) return;
            string cache = Path.Combine(toolDir, "mods", ".cache", m.Id + ".png");
            var th = new Thread(() =>
            {
                try
                {
                    Directory.CreateDirectory(Path.GetDirectoryName(cache));
                    if (!File.Exists(cache)) Updater.Download(url, cache, null, null);
                    Image img; using (var fs = File.OpenRead(cache)) img = new Bitmap(Image.FromStream(fs));
                    BeginInvoke((Action)(() => { m.Icon = img; InvalidateCards(); detail.Invalidate(); }));
                }
                catch { }
            });
            th.IsBackground = true; th.Start();
        }

        void ReloadMods()
        {
            var sel = mods.ToDictionary(m => m.Id, m => m.Selected, StringComparer.OrdinalIgnoreCase);
            mods.Clear(); LoadMods();
            foreach (var m in mods) { bool v; if (sel.TryGetValue(m.Id, out v)) m.Selected = v; }
            if (manifest != null) ApplyManifest(); else RebuildCards();
        }

        void RebuildCards()
        {
            string curId = current != null ? current.Id : null;
            listHost.SuspendLayout();
            foreach (var c in cards) c.Dispose();
            cards.Clear(); listHost.Controls.Clear();
            foreach (var m in mods)
            {
                var c = new ModCard(m); c.Picked += (s, e) => Pick((ModCard)s);
                c.Sw.Changed += (s, e) => { SaveSettings(); UpdateButtons(); };
                cards.Add(c); listHost.Controls.Add(c);
            }
            if (mods.Count == 0)
                listHost.Controls.Add(new Label { Text = "No mods found. Connect to the internet to download mods.", AutoSize = true, ForeColor = Theme.TextSub, Location = new Point(20, 20), Font = Theme.F(11f) });
            listHost.ResumeLayout();
            OnResize(EventArgs.Empty);
            var pick = cards.FirstOrDefault(c => c.Mod.Id == curId) ?? cards.FirstOrDefault();
            if (pick != null) Pick(pick); else { current = null; detail.Invalidate(); Verify(); }
        }

        // Các mod đã cài vào game nhưng khác phiên bản gói hiện có -> cần cài lại
        List<ModInfo> ReapplyMods()
        {
            string why; if (!GameOk(out why)) return new List<ModInfo>();
            return mods.Where(m => !m.RemoteOnly && !m.NeedsDownload && !removedMods.Contains(m) && Installer.IsApplied(Game, m) && Installer.AppliedVersion(Game, m) != m.Version).ToList();
        }
        List<ModInfo> UpdMods() { return mods.Where(m => !m.RemoteOnly && m.NeedsDownload && !removedMods.Contains(m)).ToList(); }

        void RefreshBanner()
        {
            var parts = new List<string>();
            if (toolNewVer.Length > 0) parts.Add("Mod Tool v" + toolNewVer);
            foreach (var m in UpdMods()) parts.Add(m.Name + " v" + m.RemoteVersion);
            foreach (var m in ReapplyMods()) parts.Add(m.Name + " v" + m.Version + " (re-apply)");
            foreach (var m in removedMods) parts.Add("remove " + m.Name);
            if (pendingFiles.Count > 0) parts.Add(pendingFiles.Count + " tool file(s)");
            bool vis = parts.Count > 0;
            string txt = vis ? "Update available: " + string.Join(", ", parts) + (toolNewVer.Length > 0 && toolNotes.Length > 0 ? " — " + toolNotes : "") : "";
            if (banner.Visible != vis) { banner.Visible = vis; OnResize(EventArgs.Empty); }
            banner.Text = txt;
        }

        void UpdateAll()
        {
            if (busyPct >= 0) return;
            string why; bool gameOk = GameOk(out why);
            var upd = UpdMods(); var re = ReapplyMods(); var rem = removedMods.ToList(); var files = pendingFiles.ToList();
            bool tool = toolNewUrl.Length > 0 && toolNewVer.Length > 0;
            bool touchGame = gameOk && (re.Count > 0 || upd.Concat(rem).Any(m => Installer.IsApplied(Game, m)));
            var lines = new List<string>();
            if (tool) lines.Add("• Mod Tool v" + Updater.ToolVersion + " → v" + toolNewVer + (toolNotes.Length > 0 ? "  (" + toolNotes + ")" : ""));
            foreach (var m in upd) lines.Add("• " + m.Name + " v" + m.Version + " → v" + m.RemoteVersion + (m.RemoteSize > 0 ? "  (" + Updater.Mb(m.RemoteSize) + ")" : "") + (gameOk && Installer.IsApplied(Game, m) ? "  — re-applied to the game" : ""));
            foreach (var m in re) lines.Add("• " + m.Name + " v" + m.Version + " — re-applied to the game");
            foreach (var m in rem) lines.Add("• Remove " + m.Name + (gameOk && Installer.IsApplied(Game, m) ? "  — rolled back from the game" : ""));
            if (files.Count > 0) lines.Add("• " + files.Count + " tool file(s)");
            if (lines.Count == 0) return;
            if (MessageBox.Show(this, "Install these updates?\n\n" + string.Join("\n", lines) + (tool ? "\n\nThe tool will restart afterwards." : ""), "Update", MessageBoxButtons.OKCancel, MessageBoxIcon.Question) != DialogResult.OK) return;
            if (touchGame && !CheckRunning()) return;
            string game = gameOk ? Game : null, td = toolDir;
            RunBusy("Updating...", p => Installer.WithHooks(game, td, () =>
            {
                foreach (var f in files) { p("Updating " + Updater.Str(f, "path"), 0); Updater.SyncFile(td, f); }
                foreach (var m0 in upd)
                {
                    var m = m0; Action<string, int> pp = (s2, n) => p(m0.Name + ": " + s2, n);
                    string tmp = Updater.FetchModPackage(td, m, pp);
                    bool applied = game != null && Installer.IsApplied(game, m);
                    if (applied) Installer.Rollback(game, m, (s2, n) => pp("Removing old version - " + s2, n));
                    var nm = Updater.SwapModPackage(td, m, tmp);
                    if (applied) Installer.Apply(game, nm, pp);
                }
                foreach (var m in re)
                {
                    Action<string, int> pp = (s2, n) => p(m.Name + ": " + s2, n);
                    Installer.Rollback(game, m, pp); Installer.Apply(game, m, pp);
                }
                foreach (var m in rem)
                {
                    if (game != null && Installer.IsApplied(game, m)) Installer.Rollback(game, m, (s2, n) => p(m.Name + ": " + s2, n));
                    if (Directory.Exists(m.Dir)) Directory.Delete(m.Dir, true);
                }
            }), tool ? null : "Update completed.", tool ? (Action)(() => UpdateTool(false)) : null);
        }

        void UpdateTool(bool ask)
        {
            if (toolNewUrl.Length == 0) return;
            if (ask && MessageBox.Show(this, "Download and install Mod Tool v" + toolNewVer + "?\nThe tool will restart.", "Update", MessageBoxButtons.OKCancel, MessageBoxIcon.Question) != DialogResult.OK) return;
            string exe = Application.ExecutablePath, nw = Path.Combine(toolDir, "ModTool.new.exe"), old = Path.Combine(toolDir, "ModTool.old.exe");
            SetProgress(0, "Updating Mod Tool...", "Connecting..."); UpdateButtons();
            var th = new Thread(() =>
            {
                string err = null;
                try
                {
                    Updater.Download(toolNewUrl, nw, toolNewMd5, (got, total) => BeginInvoke((Action)(() => { SetProgress(total > 0 ? (int)(got * 100 / total) : 50, "Updating Mod Tool...", "Downloading " + Updater.Mb(got) + (total > 0 ? " / " + Updater.Mb(total) : "")); })));
                    if (File.Exists(old)) File.Delete(old);
                    File.Move(exe, old);      // Windows cho phép đổi tên exe đang chạy
                    File.Move(nw, exe);
                }
                catch (Exception ex) { err = ex.Message; }
                BeginInvoke((Action)(() =>
                {
                    busyPct = -1; progress.Invalidate();
                    if (err != null) { Verify(); MessageBox.Show(this, err, "Update failed", MessageBoxButtons.OK, MessageBoxIcon.Error); return; }
                    Process.Start(new ProcessStartInfo(exe) { WorkingDirectory = toolDir, UseShellExecute = true });
                    Application.Exit();
                }));
            });
            th.IsBackground = true; th.Start();
        }

        static List<ModInfo> LocalMods(string toolDir) { return Installer.LocalMods(toolDir); }

        void LoadMods()
        {
            string md = Path.Combine(toolDir, "mods");
            if (Directory.Exists(md))
                foreach (var d in Directory.GetDirectories(md)) { var nm = Path.GetFileName(d); if (nm.StartsWith(".") || nm.EndsWith(".new")) continue; var m = ModInfo.Load(d); if (m != null) mods.Add(m); }
            mods = mods.OrderBy(m => m.Order).ThenBy(m => m.Name).ToList();
        }

        void BuildUi()
        {
            left = new DPanel { BackColor = Theme.Panel, Radius = 16 };
            right = new DPanel { BackColor = Theme.Panel, Radius = 16 };
            Controls.Add(left); Controls.Add(right);

            listHost = new Panel { AutoScroll = true, BackColor = Theme.Panel };
            left.Controls.Add(listHost);
            banner = new UpdateBanner { Visible = false }; banner.Clicked += (s, e) => UpdateAll(); left.Controls.Add(banner);

            progress = new ProgressView(this); left.Controls.Add(progress);

            detail = new DetailView(this); right.Controls.Add(detail);
            var folderLabel = new IconLabel { Text = "Game Folder", Font = Theme.F(13f, FontStyle.Bold) }; right.Controls.Add(folderLabel);
            folderBox = new TextBox { Font = Theme.FP(13f), BorderStyle = BorderStyle.None, BackColor = Color.FromArgb(240, 237, 255), ForeColor = Theme.Text };
            var folderHost = new DPanel { BackColor = Color.FromArgb(240, 237, 255), Radius = 12, BorderColor = Theme.BorderSel };
            folderHost.Controls.Add(folderBox); right.Controls.Add(folderHost);
            folderBox.TextChanged += (s, e) => { SaveSettings(); Verify(); };
            browseBtn = new RButton { Text = "", IconKind = "folder" }; browseBtn.Click += (s, e) => Browse(); right.Controls.Add(browseBtn);
            statusBox = new StatusView(this); right.Controls.Add(statusBox);
            var sep1 = new Sep(); var sep2 = new Sep(); right.Controls.Add(sep1); right.Controls.Add(sep2);
            rollBtn = new RButton { Text = "Roll Back", IconKind = "undo", Primary = false, Font = Theme.F(14f, FontStyle.Bold) }; rollBtn.Click += (s, e) => RollBack(); right.Controls.Add(rollBtn);
            startBtn = new RButton { Text = "Start", IconKind = "rocket", Font = Theme.F(14f, FontStyle.Bold) }; startBtn.Click += (s, e) => StartGame(); right.Controls.Add(startBtn);

            Resize += (s, e) => DoLayout(folderLabel, folderHost, sep1, sep2);
            RebuildCards();
            DoLayout(folderLabel, folderHost, sep1, sep2);
        }

        void DoLayout(Control folderLabel, Control folderHost, Control sep1, Control sep2)
        {
            float S = Theme.S;
            Func<float, float, float, float, Rectangle> R = (x, y, w, h) => new Rectangle((int)(x * S), (int)(y * S), (int)(w * S), (int)(h * S));
            float W = ClientSize.Width / S, H = ClientSize.Height / S, pad = 12;
            float rw = Math.Max(420, W * 0.37f), lw = W - rw - pad * 3, ph = H - pad * 2;
            left.Bounds = R(pad, pad, lw, ph);
            right.Bounds = R(pad * 2 + lw, pad, rw, ph);
            progress.Bounds = R(30, ph - 102, lw - 60, 82);
            float bh = banner.Visible ? 70 : 0;
            banner.Bounds = R(28, 16, lw - 56, 58);
            listHost.Bounds = R(14, 14 + bh, lw - 28, ph - 132 - bh);
            float cw = listHost.ClientSize.Width / S - 28, cy = 0;
            foreach (var c in cards) { c.Bounds = R(14, cy + 2, cw, 138); cy += 150; }
            float iw = rw - 52;
            detail.Bounds = R(26, 26, iw, 210);
            sep1.Bounds = R(26, 248, iw, 2);
            folderLabel.Bounds = R(30, 268, iw, 34);
            folderHost.Bounds = R(26, 310, iw - 90, 64);
            folderBox.Bounds = R(20, 18, iw - 90 - 40, 32);
            browseBtn.Bounds = R(rw - 26 - 78, 306, 78, 72);
            statusBox.Bounds = R(26, 398, iw, 118);
            sep2.Bounds = R(26, 534, iw, 2);
            float sy = Math.Max(ph - 108, 650);
            startBtn.Bounds = R(26, sy, iw, 86);
            rollBtn.Bounds = R(26, sy - 100, iw, 82);
        }

        // ---- trạng thái ----
        public ModInfo Current { get { return current; } }
        public string StatusTitle { get { return statusTitle; } }
        public string StatusSub { get { return statusSub; } }
        public int StatusKind { get { return statusKind; } }
        public int BusyPct { get { return busyPct; } }
        public string ProgTitle { get { return progTitle; } }
        public string ProgMsg { get { return progMsg; } }
        public string IdleText()
        {
            string why; if (!GameOk(out why)) return "Choose your game folder to get started";
            int on = mods.Count(m => m.Selected), pend = PendingChanges().Count;
            return on + " mod(s) enabled" + (pend > 0 ? "   •   " + pend + " change(s) will be applied when you press Start" : "   •   All mods are up to date");
        }
        void SetProgress(int pct, string title, string msg) { busyPct = pct; progTitle = title; progMsg = msg; progress.Invalidate(); }
        string Game { get { return folderBox.Text.Trim().Trim('"').TrimEnd('\\'); } }

        void Pick(ModCard c)
        {
            foreach (var x in cards) { x.Selected = x == c; x.Invalidate(); }
            current = c.Mod; detail.Invalidate(); Verify();
        }

        void Browse()
        {
            using (var d = new FolderBrowserDialog { Description = "Select the game folder (the folder that contains bin32 and Resource), e.g. D:\\game\\jifeng", ShowNewFolderButton = false })
            {
                if (Directory.Exists(Game)) d.SelectedPath = Game;
                if (d.ShowDialog(this) == DialogResult.OK) folderBox.Text = d.SelectedPath;
            }
        }

        bool GameOk(out string why)
        {
            why = "";
            if (Game.Length == 0) { why = "Choose your game folder (e.g. D:\\game\\jifeng)."; return false; }
            if (!Directory.Exists(Game)) { why = "Folder does not exist."; return false; }
            if (!File.Exists(Path.Combine(Game, "bin32", "JFZR.exe")) || !Directory.Exists(Path.Combine(Game, "Resource")))
            { why = "This is not the game folder (bin32\\JFZR.exe and Resource were not found)."; return false; }
            return true;
        }

        void Verify()
        {
            if (busyPct >= 0) return;
            foreach (var c in cards) { c.Status = ""; c.Status2 = c.Mod.RemoteOnly ? "Download " + (c.Mod.RemoteSize > 0 ? Updater.Mb(c.Mod.RemoteSize) : "") : c.Mod.NeedsDownload ? "Update v" + c.Mod.RemoteVersion : removedMods.Contains(c.Mod) ? "Discontinued" : ""; }
            RefreshBanner();
            string why;
            if (!GameOk(out why)) { SetStatus(folderBox.Text.Trim().Length == 0 ? 0 : 3, folderBox.Text.Trim().Length == 0 ? "No game folder selected" : "Verification Failed", why); UpdateButtons(); InvalidateCards(); return; }
            foreach (var c in cards) if (Installer.IsApplied(Game, c.Mod)) c.Status = "Installed";
            foreach (var c in cards) c.Status2 = c.Mod.RemoteOnly ? "Download " + (c.Mod.RemoteSize > 0 ? Updater.Mb(c.Mod.RemoteSize) : "") : c.Mod.NeedsDownload ? "Update v" + c.Mod.RemoteVersion : "";
            var reap = ReapplyMods();
            foreach (var c in cards) { if (removedMods.Contains(c.Mod)) c.Status2 = "Discontinued"; else if (c.Mod.TooNew) c.Status2 = "Needs tool v" + c.Mod.MinTool; else if (reap.Contains(c.Mod)) c.Status2 = "Re-apply needed"; }
            InvalidateCards(); RefreshBanner();
            string ver = "unknown";
            var m = current;
            string exeMd5 = "";
            try { exeMd5 = Installer.Md5(Path.Combine(Game, "bin32", "JFZR.exe")); } catch { }
            if (m != null && m.GameMd5.Length > 0 && exeMd5 == m.GameMd5) ver = m.GameVersion;
            else if (m != null && m.GameMd5.Length > 0) ver = "different build (" + exeMd5.Substring(0, Math.Min(8, exeMd5.Length)) + ")";
            if (m != null && Installer.IsApplied(Game, m)) { SetStatus(1, "Verification Successful!", "Game version: " + ver + "   •   " + m.Name + " is installed"); }
            else if (m != null)
            {
                int diff = 0, missing = 0;
                foreach (var kv in m.Originals)
                {
                    var f = Path.Combine(Game, kv.Key);
                    if (!File.Exists(f)) { if (kv.Value != "new") missing++; continue; }
                    if (kv.Value == "new") continue;
                    try { if (Installer.Md5(f) != kv.Value) diff++; } catch { diff++; }
                }
                if (diff + missing == 0) SetStatus(1, "Verification Successful!", "Game version: " + ver);
                else SetStatus(2, "Game files differ", "Game version: " + ver + "   •   " + (diff + missing) + " file(s) differ from the expected version. The mod may still work.");
            }
            else SetStatus(1, "Verification Successful!", "Game version: " + ver);
            UpdateButtons();
        }
        void InvalidateCards() { foreach (var c in cards) c.Invalidate(); }

        void SetStatus(int kind, string t, string s) { statusKind = kind; statusTitle = t; statusSub = s; statusBox.Invalidate(); }

        void UpdateButtons()
        {
            string why; bool ok = GameOk(out why) && busyPct < 0;
            progress.Invalidate();
            rollBtn.Enabled = ok && mods.Any(m => Installer.IsApplied(Game, m));
            startBtn.Enabled = ok;
            browseBtn.Enabled = busyPct < 0; folderBox.Enabled = busyPct < 0;
            foreach (var c in cards) c.Sw.Enabled = busyPct < 0;
        }

        bool CheckRunning()
        {
            var run = Installer.RunningFrom(Game);
            if (run.Count == 0) return true;
            MessageBox.Show(this, "Please close the game, launcher and server first:\n\n" + string.Join("\n", run), "Game is running", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            return false;
        }

        void RunBusy(string title, Action<Action<string, int>> work, string doneMsg, Action after = null)
        {
            SetProgress(0, title, "Starting..."); UpdateButtons();
            string game = Game;
            var th = new Thread(() =>
            {
                string err = null;
                try { work((msg, pct) => BeginInvoke((Action)(() => SetProgress(pct, title, msg)))); }
                catch (Exception ex) { err = ex.Message; }
                BeginInvoke((Action)(() =>
                {
                    busyPct = -1; progress.Invalidate(); ReloadMods(); Verify();
                    if (err != null) { SetStatus(3, "Error", err); MessageBox.Show(this, err, "Error", MessageBoxButtons.OK, MessageBoxIcon.Error); }
                    else { if (doneMsg != null) MessageBox.Show(this, doneMsg, "Mod Tool", MessageBoxButtons.OK, MessageBoxIcon.Information); if (after != null) after(); }
                }));
            });
            th.IsBackground = true; th.Start();
        }

        // Những thay đổi cần làm trước khi mở game: cài mod đang bật (mới/cập nhật), gỡ mod đã tắt
        class Change { public ModInfo Mod; public bool Remove; }
        List<Change> PendingChanges()
        {
            var res = new List<Change>(); string why; if (!GameOk(out why)) return res;
            foreach (var m in mods)
            {
                bool ap = !m.RemoteOnly && Installer.IsApplied(Game, m);
                if (m.TooNew) continue;
                if (m.Selected && !removedMods.Contains(m) && (!ap || m.NeedsDownload || Installer.AppliedVersion(Game, m) != m.Version)) res.Add(new Change { Mod = m });
                else if (!m.Selected && ap) res.Add(new Change { Mod = m, Remove = true });
            }
            return res;
        }

        void RollBack()
        {
            string why; if (!GameOk(out why)) return;
            if (!CheckRunning()) return;
            var ap = mods.Where(m => Installer.IsApplied(Game, m)).ToList();
            var target = current != null && ap.Contains(current) ? new List<ModInfo> { current } : ap;
            if (target.Count == 0) return;
            if (MessageBox.Show(this, "Restore the original game files for:\n\n" + string.Join("\n", target.Select(m => "• " + m.Name)), "Roll Back", MessageBoxButtons.OKCancel, MessageBoxIcon.Question) != DialogResult.OK) return;
            string game = Game;
            string td = toolDir;
            RunBusy("Rolling back...", p => Installer.WithHooks(game, td, () => { foreach (var m in target) Installer.Rollback(game, m, (s, n) => p(m.Name + ": " + s, n)); }), "Original files restored.");
        }

        void StartGame()
        {
            string why; if (!GameOk(out why)) return;
            var ch = PendingChanges();
            if (ch.Count == 0) { MessageBox.Show(this, "All enabled mods are already applied.", "Mod Tool", MessageBoxButtons.OK, MessageBoxIcon.Information); return; }
            if (!CheckRunning()) return;
            var lines = ch.Select(c => "• " + (c.Remove ? "Remove " + c.Mod.Name
                : c.Mod.Name + (c.Mod.NeedsDownload ? (c.Mod.RemoteOnly ? "" : " v" + c.Mod.RemoteVersion) + " (download" + (c.Mod.RemoteSize > 0 ? " " + Updater.Mb(c.Mod.RemoteSize) : "") + ")" : "")
                  + (Installer.IsApplied(Game, c.Mod) ? " (update)" : " (install)")));
            if (MessageBox.Show(this, "These changes will be applied to\n" + Game + ":\n\n" + string.Join("\n", lines) + "\n\nOriginal files are backed up and can be restored with Roll Back.", "Start", MessageBoxButtons.OKCancel, MessageBoxIcon.Question) != DialogResult.OK) return;
            string game = Game, td = toolDir;
            RunBusy("Applying mods...", p => Installer.WithHooks(game, td, () =>
            {
                foreach (var c in ch)
                {
                    var m = c.Mod; var m0 = m; Action<string, int> pp = (s2, n) => p(m0.Name + ": " + s2, n);
                    if (c.Remove) { Installer.Rollback(game, m, pp); continue; }
                    string tmp = m.NeedsDownload ? Updater.FetchModPackage(td, m, pp) : null;
                    if (Installer.IsApplied(game, m)) Installer.Rollback(game, m, (s2, n) => pp("Removing old version - " + s2, n));
                    if (tmp != null) m = Updater.SwapModPackage(td, m, tmp);
                    Installer.Apply(game, m, pp);
                }
            }), "Done! Enabled mods have been applied.\nYou can now start the game from the launcher.");
        }

        void LoadSettings()
        {
            string g = "";
            if (File.Exists(settingsFile))
                foreach (var l in File.ReadAllLines(settingsFile, Encoding.UTF8)) if (l.StartsWith("game=")) g = l.Substring(5);
            if (g.Length == 0)
            {   // đoán: thư mục tool nằm trong thư mục game
                var parent = Directory.GetParent(toolDir);
                if (parent != null && File.Exists(Path.Combine(parent.FullName, "bin32", "JFZR.exe"))) g = parent.FullName;
            }
            folderBox.Text = g;
        }
        void LoadToggles()
        {
            if (!File.Exists(settingsFile)) return;
            foreach (var l in File.ReadAllLines(settingsFile, Encoding.UTF8))
                if (l.StartsWith("on="))
                {
                    var on = new HashSet<string>(l.Substring(3).Split(',').Select(x => x.Trim()), StringComparer.OrdinalIgnoreCase);
                    foreach (var m in mods) m.Selected = on.Contains(m.Id);
                    savedOn = on;
                }
        }
        HashSet<string> savedOn;
        void SaveSettings()
        {
            if (savedOn == null) savedOn = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            foreach (var m in mods) { if (m.Selected) savedOn.Add(m.Id); else savedOn.Remove(m.Id); }
            try { File.WriteAllText(settingsFile, "game=" + Game + "\r\non=" + string.Join(",", savedOn) + "\r\n", Encoding.UTF8); } catch { }
        }

        // ---- vẽ dùng chung ----
        public static void DrawModIcon(Graphics g, ModInfo m, RectangleF r, float rad)
        {
            if (m.Icon != null) { Theme.DrawImageRound(g, m.Icon, r, rad); return; }
            using (var p = Theme.Round(r, rad)) using (var lb = new LinearGradientBrush(r, Color.FromArgb(124, 98, 245), Color.FromArgb(76, 160, 255), 45f)) g.FillPath(lb, p);
            string t = m.Name.Length > 0 ? m.Name.Substring(0, 1) : "?";
            using (var f = Theme.F(r.Height * 0.32f, FontStyle.Bold))
            { var sz = g.MeasureString(t, f); g.DrawString(t, f, Brushes.White, r.X + (r.Width - sz.Width) / 2, r.Y + (r.Height - sz.Height) / 2); }
        }
        public static float DrawChip(Graphics g, string text, float x, float y, Font f, Color? bg = null, Color? fg = null)
        {
            var sz = g.MeasureString(text, f);
            var r = new RectangleF(x, y, sz.Width + 14, sz.Height + 6);
            Theme.Fill(g, r, r.Height / 2, bg ?? Theme.AccentSoft);
            using (var b = new SolidBrush(fg ?? Theme.Accent)) g.DrawString(text, f, b, x + 7, y + 3);
            return r.Right;
        }
    }

    // Thanh tiến trình (thay chỗ nút Run Selected Mods)
    class ProgressView : Control
    {
        MainForm f;
        public ProgressView(MainForm f) { this.f = f; SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true); BackColor = Theme.Panel; }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; float W, H; Theme.Begin(g, this, out W, out H);
            var r = new RectangleF(1, 1, W - 3, H - 3);
            Theme.Fill(g, r, 12, Theme.AccentSoft); Theme.Stroke(g, r, 12, Theme.BorderSel, 1.4f);
            bool busy = f.BusyPct >= 0;
            var sf = new StringFormat { Trimming = StringTrimming.EllipsisCharacter, FormatFlags = StringFormatFlags.NoWrap };
            var track = new RectangleF(22, H - 28, W - 44, 10);
            Theme.Fill(g, track, 5, Color.FromArgb(221, 214, 254));
            if (busy)
            {
                float pct = Math.Max(0, Math.Min(100, f.BusyPct));
                Theme.Fill(g, new RectangleF(track.X, track.Y, Math.Max(10, track.Width * pct / 100f), track.Height), 5, Theme.Accent);
                using (var b = new SolidBrush(Theme.Accent)) g.DrawString(f.ProgTitle, Theme.F(12.5f, FontStyle.Bold), b, new RectangleF(22, 10, W - 120, 24), sf);
                using (var b = new SolidBrush(Theme.Accent)) { var t = (int)pct + "%"; var fn = Theme.F(12.5f, FontStyle.Bold); var sz = g.MeasureString(t, fn); g.DrawString(t, fn, b, W - 22 - sz.Width, 10); }
                using (var b = new SolidBrush(Theme.TextSub)) g.DrawString(f.ProgMsg, Theme.F(10.5f), b, new RectangleF(22, 34, W - 44, 20), sf);
            }
            else
            {
                using (var b = new SolidBrush(Theme.Accent)) g.DrawString("Ready", Theme.F(12.5f, FontStyle.Bold), b, new RectangleF(22, 10, W - 44, 24), sf);
                using (var b = new SolidBrush(Theme.TextSub)) g.DrawString(f.IdleText(), Theme.F(10.5f), b, new RectangleF(22, 34, W - 44, 20), sf);
            }
        }
    }

    class UpdateBanner : Control
    {
        public event EventHandler Clicked; bool _hover;
        public UpdateBanner() { SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true); BackColor = Theme.Panel; Cursor = Cursors.Hand; }
        protected override void OnMouseEnter(EventArgs e) { _hover = true; Invalidate(); base.OnMouseEnter(e); }
        protected override void OnMouseLeave(EventArgs e) { _hover = false; Invalidate(); base.OnMouseLeave(e); }
        protected override void OnTextChanged(EventArgs e) { Invalidate(); base.OnTextChanged(e); }
        protected override void OnClick(EventArgs e) { if (Enabled && Clicked != null) Clicked(this, e); base.OnClick(e); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; float W, H; Theme.Begin(g, this, out W, out H);
            var r = new RectangleF(1, 1, W - 3, H - 3);
            Theme.Fill(g, r, 12, Theme.WarnBg); Theme.Stroke(g, r, 12, Theme.WarnBorder, 1.4f);
            using (var b = new SolidBrush(Theme.WarnText)) using (var sf = new StringFormat { Trimming = StringTrimming.EllipsisCharacter, FormatFlags = StringFormatFlags.NoWrap, LineAlignment = StringAlignment.Center })
                g.DrawString("\u2B06  " + Text, Theme.F(11.5f, FontStyle.Bold), b, new RectangleF(18, 0, W - 170, H), sf);
            var br = new RectangleF(W - 140, 10, 124, H - 20);
            Theme.Fill(g, br, 10, _hover ? Theme.AccentHover : Theme.Accent);
            using (var f = Theme.F(11f, FontStyle.Bold)) { var sz = g.MeasureString("Update now", f); g.DrawString("Update now", f, Brushes.White, br.X + (br.Width - sz.Width) / 2, br.Y + (br.Height - sz.Height) / 2); }
        }
    }

    class DPanel : Panel
    {
        public int Radius = 12; public Color BorderColor = Color.Empty;
        public DPanel() { DoubleBuffered = true; }
        protected override void OnPaintBackground(PaintEventArgs e)
        {
            var g = e.Graphics; float W, H; Theme.Begin(g, this, out W, out H);
            using (var b = new SolidBrush(Parent != null ? Parent.BackColor : Theme.Bg)) g.FillRectangle(b, 0, 0, W + 1, H + 1);
            var r = new RectangleF(0.5f, 0.5f, W - 1.5f, H - 1.5f);
            Theme.Fill(g, r, Radius, BackColor);
            Theme.Stroke(g, r, Radius, BorderColor != Color.Empty ? BorderColor : Color.FromArgb(230, 226, 248), 1.2f);
        }
    }
    class Sep : Control { protected override void OnPaint(PaintEventArgs e) { using (var b = new SolidBrush(Theme.Border)) e.Graphics.FillRectangle(b, 0, 0, Width, 1); } public Sep() { BackColor = Theme.Panel; } }
    class IconLabel : Control
    {
        public IconLabel() { SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer, true); BackColor = Theme.Panel; }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; float W, H; Theme.Begin(g, this, out W, out H);
            RButton.DrawIcon(g, "folder", new RectangleF(2, 5, 26, 22), Color.FromArgb(52, 48, 110));
            using (var b = new SolidBrush(Theme.Text)) g.DrawString(Text, Font, b, 42, 3);
        }
    }

    class DetailView : Control
    {
        MainForm f;
        public DetailView(MainForm form) { f = form; SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true); BackColor = Theme.Panel; }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; float W, H; Theme.Begin(g, this, out W, out H);
            var m = f.Current; if (m == null) return;
            var ir = new RectangleF(0, 14, 176, 176);
            MainForm.DrawModIcon(g, m, ir, 26);
            float x = ir.Right + 24;
            using (var tb = new SolidBrush(Theme.Text)) g.DrawString(m.Name, Theme.F(20f, FontStyle.Bold), tb, new RectangleF(x, 20, W - x, 80));
            var nameH = g.MeasureString(m.Name, Theme.F(20f, FontStyle.Bold), (int)(W - x)).Height;
            float cy = 18 + nameH + 6;
            MainForm.DrawChip(g, m.Tag, x, cy, Theme.F(12f, FontStyle.Bold));
            using (var sb = new SolidBrush(Theme.TextSub)) g.DrawString(m.Desc, Theme.F(11f), sb, new RectangleF(x, cy + 40, W - x, H - cy - 40));
        }
    }

    class StatusView : Control
    {
        MainForm f;
        public StatusView(MainForm form) { f = form; SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true); BackColor = Theme.Panel; }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; float W, H; Theme.Begin(g, this, out W, out H);
            int k = f.StatusKind; if (k == 0 && f.StatusTitle.Length == 0) return;
            Color bg = Theme.OkBg, bd = Theme.OkBorder, tx = Theme.OkText;
            if (k == 2) { bg = Theme.WarnBg; bd = Theme.WarnBorder; tx = Theme.WarnText; }
            if (k == 3) { bg = Theme.ErrBg; bd = Theme.ErrBorder; tx = Theme.ErrText; }
            if (k == 4 || k == 0) { bg = Color.FromArgb(240, 237, 255); bd = Theme.BorderSel; tx = Theme.Accent; }
            var r = new RectangleF(1, 1, W - 3, H - 3);
            Theme.Fill(g, r, 14, bg); Theme.Stroke(g, r, 14, bd, 1.4f);
            var c = new RectangleF(24, H / 2f - 32, 64, 64);
            using (var b = new SolidBrush(tx)) g.FillEllipse(b, c);
            using (var p = new Pen(Color.White, 5.5f) { StartCap = LineCap.Round, EndCap = LineCap.Round, LineJoin = LineJoin.Round })
            {
                float cx = c.X + 32, cy = c.Y + 32;
                if (k == 1) g.DrawLines(p, new[] { new PointF(cx - 13, cy + 1), new PointF(cx - 4, cy + 10), new PointF(cx + 14, cy - 9) });
                else if (k == 3) { g.DrawLine(p, cx - 10, cy - 10, cx + 10, cy + 10); g.DrawLine(p, cx + 10, cy - 10, cx - 10, cy + 10); }
                else if (k == 4) { g.DrawArc(p, cx - 14, cy - 14, 28, 28, (Environment.TickCount / 4) % 360, 270); }
                else { g.DrawLine(p, cx, cy - 14, cx, cy + 3); g.FillEllipse(Brushes.White, cx - 3.5f, cy + 9, 7, 7); }
            }
            float x = c.Right + 22;
            using (var b = new SolidBrush(tx)) g.DrawString(f.StatusTitle, Theme.F(14f, FontStyle.Bold), b, x, 20);
            using (var b = new SolidBrush(Theme.TextSub)) g.DrawString(f.StatusSub, Theme.F(11f), b, new RectangleF(x, 54, W - x - 14, H - 58));
            if (k == 4 && f.BusyPct >= 0)
            {
                var pr = new RectangleF(x, H - 20, W - x - 24, 8);
                Theme.Fill(g, pr, 4, Color.FromArgb(220, 214, 250));
                Theme.Fill(g, new RectangleF(pr.X, pr.Y, Math.Max(8, pr.Width * f.BusyPct / 100f), pr.Height), 4, Theme.Accent);
            }
        }
        public StatusView() { }
        System.Windows.Forms.Timer spin;
        protected override void OnHandleCreated(EventArgs e)
        {
            base.OnHandleCreated(e);
            spin = new System.Windows.Forms.Timer { Interval = 40 }; spin.Tick += (s, a) => { if (f != null && f.StatusKind == 4) Invalidate(); }; spin.Start();
        }
    }

    static class Program
    {
        [STAThread]
        static int Main(string[] args)
        {
            if (args.Length == 3 && (args[0] == "--apply" || args[0] == "--rollback"))
            {   // chế độ dòng lệnh (kiểm thử): ModTool.exe --apply|--rollback <game> <modId>
                string log = Path.Combine(Path.GetDirectoryName(Application.ExecutablePath), "cli.log");
                try
                {
                    var m = ModInfo.Load(Path.Combine(Path.GetDirectoryName(Application.ExecutablePath), "mods", args[2]));
                    Action<string, int> pr = (t, n) => File.AppendAllText(log, n + "% " + t + "\r\n");
                    string td = Path.GetDirectoryName(Application.ExecutablePath);
                    Installer.WithHooks(args[1], td, () => { if (args[0] == "--apply") Installer.Apply(args[1], m, pr); else Installer.Rollback(args[1], m, pr); });
                    File.AppendAllText(log, "OK\r\n"); return 0;
                }
                catch (Exception ex) { File.AppendAllText(log, "ERROR " + ex + "\r\n"); return 1; }
            }
            try { SetProcessDPIAware(); } catch { }
            using (var g = Graphics.FromHwnd(IntPtr.Zero)) Theme.S = g.DpiX / 96f;
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.Run(new MainForm());
            return 0;
        }
        [DllImport("user32.dll")] static extern bool SetProcessDPIAware();
    }
}
