// Vá launcher (启动器.exe): nút Play tự disable + hiện "Game running" khi JFZR.exe đang chạy.
// Dùng: PlayBtnPatch.exe apply|revert|status <đường dẫn launcher>
using System;
using System.IO;
using System.Linq;
using dnlib.DotNet;
using dnlib.DotNet.Emit;
using dnlib.DotNet.Writer;

static class P
{
    const string Marker = "ModPlayState";
    static int Main(string[] a)
    {
        if (a.Length < 2) { Console.WriteLine("usage: apply|revert|status <launcher.exe>"); return 2; }
        try
        {
            string path = a[1], data = null;
            if (Directory.Exists(path))
            {   // thư mục game -> 启动器.exe; giữ bản gốc ở <game>\.modtool\playbtn\hook để gỡ trả đúng từng byte
                data = Path.Combine(path, ".modtool", "playbtn", "hook");
                path = Path.Combine(path, "\u542F\u52A8\u5668.exe");
            }
            if (!File.Exists(path)) { Console.WriteLine("ERR: launcher not found: " + path); return 4; }
            byte[] raw = File.ReadAllBytes(path);
            if (a[0] == "revert" && data != null && File.Exists(Path.Combine(data, "orig.bin")) && File.Exists(Path.Combine(data, "patched.md5"))
                && File.ReadAllText(Path.Combine(data, "patched.md5")).Trim() == Md5(raw))
            {   // file vẫn đúng là bản do mình vá ra -> trả lại bản gốc nguyên vẹn
                File.Copy(Path.Combine(data, "orig.bin"), path, true); Directory.Delete(data, true);
                Console.WriteLine("OK revert (restored original)"); return 0;
            }
            var mod = ModuleDefMD.Load(raw);
            var t = mod.GetTypes().FirstOrDefault(x => x.Methods.Any(m => m.Name == "UpdateControls") && x.Fields.Any(f => f.Name == "play"));
            if (t == null) { Console.WriteLine("ERR: UpdateControls/play not found"); return 3; }
            var upd = t.Methods.First(m => m.Name == "UpdateControls");
            var old = t.Methods.FirstOrDefault(m => m.Name == Marker);
            if (a[0] == "status") { Console.WriteLine(old != null ? "PATCHED" : "CLEAN"); return 0; }
            if (a[0] == "apply")
            {
                if (old != null) { Console.WriteLine("OK already patched"); return 0; }
                var ms = Build(mod, t);
                t.Methods.Add(ms);
                var body = upd.Body;
                foreach (var ret in body.Instructions.Where(i => i.OpCode == OpCodes.Ret).ToList())
                {
                    // chèn trước ret: this.ModPlayState(); ret  (giữ nhãn nhảy tới ret)
                    int idx = body.Instructions.IndexOf(ret);
                    var ld = Instruction.Create(OpCodes.Ldarg_0);
                    body.Instructions.Insert(idx + 1, Instruction.Create(OpCodes.Ret));
                    ret.OpCode = OpCodes.Call; ret.Operand = ms;
                    body.Instructions.Insert(idx, ld);
                    Retarget(body, ret, ld);
                }
            }
            else if (a[0] == "revert")
            {
                if (old == null) { Console.WriteLine("OK not patched"); return 0; }
                var body = upd.Body;
                foreach (var c in body.Instructions.Where(i => i.OpCode == OpCodes.Call && i.Operand == old).ToList())
                {
                    int idx = body.Instructions.IndexOf(c);
                    var ld = body.Instructions[idx - 1]; var ret = body.Instructions[idx + 1];
                    body.Instructions.RemoveAt(idx + 1);          // ret thêm vào
                    c.OpCode = OpCodes.Ret; c.Operand = null;    // call -> ret
                    Retarget(body, ld, c);
                    body.Instructions.Remove(ld);
                }
                t.Methods.Remove(old);
            }
            else { Console.WriteLine("unknown command"); return 2; }
            upd.Body.SimplifyBranches(); upd.Body.OptimizeBranches();
            string tmp = path + ".tmp";
            var opt = new ModuleWriterOptions(mod); opt.MetadataOptions.Flags |= MetadataFlags.PreserveAll;
            mod.Write(tmp, opt);
            mod.Dispose();
            File.Copy(tmp, path, true); File.Delete(tmp);
            if (data != null)
            {
                if (a[0] == "apply") { Directory.CreateDirectory(data); File.WriteAllBytes(Path.Combine(data, "orig.bin"), raw); File.WriteAllText(Path.Combine(data, "patched.md5"), Md5(File.ReadAllBytes(path))); }
                else if (Directory.Exists(data)) Directory.Delete(data, true);
            }
            Console.WriteLine("OK " + a[0]);
            return 0;
        }
        catch (Exception ex) { Console.WriteLine("ERR: " + ex.Message); return 1; }
    }

    static string Md5(byte[] b) { using (var h = System.Security.Cryptography.MD5.Create()) return BitConverter.ToString(h.ComputeHash(b)).Replace("-", "").ToLowerInvariant(); }

    // Các lệnh nhảy/handler đang trỏ tới 'from' chuyển sang 'to'
    static void Retarget(CilBody body, Instruction from, Instruction to)
    {
        foreach (var i in body.Instructions)
        {
            if (i.Operand == from) i.Operand = to;
            var arr = i.Operand as Instruction[];
            if (arr != null) for (int k = 0; k < arr.Length; k++) if (arr[k] == from) arr[k] = to;
        }
        foreach (var h in body.ExceptionHandlers)
        {
            if (h.TryStart == from) h.TryStart = to; if (h.TryEnd == from) h.TryEnd = to;
            if (h.HandlerStart == from) h.HandlerStart = to; if (h.HandlerEnd == from) h.HandlerEnd = to;
            if (h.FilterStart == from) h.FilterStart = to;
        }
    }

    // private void ModPlayState() {
    //   try { bool run = Process.GetProcessesByName("JFZR").Length > 0;
    //     var p = play.Content as Panel; TextBlock tb = (p != null && p.Children.Count > 1) ? p.Children[1] as TextBlock : null;
    //     if (run) { play.IsEnabled = false; if (tb != null) { if (tb.Tag == null) tb.Tag = tb.Text; tb.Text = "Game running"; } }
    //     else if (tb != null && tb.Tag is string) { tb.Text = (string)tb.Tag; tb.Tag = null; }
    //   } catch {} }
    static MethodDef Build(ModuleDef mod, TypeDef t)
    {
        var play = t.Fields.First(f => f.Name == "play");
        var m = new MethodDefUser(Marker, MethodSig.CreateInstance(mod.CorLibTypes.Void), MethodImplAttributes.IL | MethodImplAttributes.Managed, MethodAttributes.Private | MethodAttributes.HideBySig);
        var b = new CilBody(); m.Body = b; b.InitLocals = true;
        var imp = new Importer(mod);
        var getProcs = imp.Import(typeof(System.Diagnostics.Process).GetMethod("GetProcessesByName", new[] { typeof(string) }));
        var getContent = imp.Import(typeof(System.Windows.Controls.ContentControl).GetProperty("Content").GetGetMethod());
        var panelT = imp.Import(typeof(System.Windows.Controls.Panel));
        var tbT = imp.Import(typeof(System.Windows.Controls.TextBlock));
        var getChildren = imp.Import(typeof(System.Windows.Controls.Panel).GetProperty("Children").GetGetMethod());
        var getCount = imp.Import(typeof(System.Windows.Controls.UIElementCollection).GetProperty("Count").GetGetMethod());
        var getItem = imp.Import(typeof(System.Windows.Controls.UIElementCollection).GetMethod("get_Item"));
        var setEnabled = imp.Import(typeof(System.Windows.UIElement).GetProperty("IsEnabled").GetSetMethod());
        var getTag = imp.Import(typeof(System.Windows.FrameworkElement).GetProperty("Tag").GetGetMethod());
        var setTag = imp.Import(typeof(System.Windows.FrameworkElement).GetProperty("Tag").GetSetMethod());
        var getText = imp.Import(typeof(System.Windows.Controls.TextBlock).GetProperty("Text").GetGetMethod());
        var setText = imp.Import(typeof(System.Windows.Controls.TextBlock).GetProperty("Text").GetSetMethod());
        var exT = imp.Import(typeof(Exception));
        var lRun = new Local(mod.CorLibTypes.Boolean); var lP = new Local(panelT.ToTypeSig()); var lTb = new Local(tbT.ToTypeSig());
        b.Variables.Add(lRun); b.Variables.Add(lP); b.Variables.Add(lTb);
        var I = b.Instructions;
        var end = Instruction.Create(OpCodes.Ret);
        var leave1 = Instruction.Create(OpCodes.Leave, end);
        var noTb = Instruction.Create(OpCodes.Ldnull);
        var haveTb = Instruction.Create(OpCodes.Stloc, lTb);
        var notRun = Instruction.Create(OpCodes.Ldloc, lTb);
        Action<Instruction> E = x => I.Add(x);
        var tryStart = Instruction.Create(OpCodes.Ldstr, "JFZR");
        E(tryStart); E(Instruction.Create(OpCodes.Call, getProcs)); E(Instruction.Create(OpCodes.Ldlen)); E(Instruction.Create(OpCodes.Conv_I4));
        E(Instruction.Create(OpCodes.Ldc_I4_0)); E(Instruction.Create(OpCodes.Cgt)); E(Instruction.Create(OpCodes.Stloc, lRun));
        E(Instruction.Create(OpCodes.Ldarg_0)); E(Instruction.Create(OpCodes.Ldfld, play)); E(Instruction.Create(OpCodes.Callvirt, getContent));
        E(Instruction.Create(OpCodes.Isinst, panelT)); E(Instruction.Create(OpCodes.Stloc, lP));
        // tb = (p != null && p.Children.Count > 1) ? p.Children[1] as TextBlock : null
        E(Instruction.Create(OpCodes.Ldloc, lP)); E(Instruction.Create(OpCodes.Brfalse, noTb));
        E(Instruction.Create(OpCodes.Ldloc, lP)); E(Instruction.Create(OpCodes.Callvirt, getChildren)); E(Instruction.Create(OpCodes.Callvirt, getCount));
        E(Instruction.Create(OpCodes.Ldc_I4_2)); E(Instruction.Create(OpCodes.Blt, noTb));
        E(Instruction.Create(OpCodes.Ldloc, lP)); E(Instruction.Create(OpCodes.Callvirt, getChildren)); E(Instruction.Create(OpCodes.Ldc_I4_1)); E(Instruction.Create(OpCodes.Callvirt, getItem));
        E(Instruction.Create(OpCodes.Isinst, tbT)); E(Instruction.Create(OpCodes.Br, haveTb));
        E(noTb); E(haveTb);
        // if (run)
        E(Instruction.Create(OpCodes.Ldloc, lRun)); E(Instruction.Create(OpCodes.Brfalse, notRun));
        E(Instruction.Create(OpCodes.Ldarg_0)); E(Instruction.Create(OpCodes.Ldfld, play)); E(Instruction.Create(OpCodes.Ldc_I4_0)); E(Instruction.Create(OpCodes.Callvirt, setEnabled));
        E(Instruction.Create(OpCodes.Ldloc, lTb)); E(Instruction.Create(OpCodes.Brfalse, leave1));
        var skipTag = Instruction.Create(OpCodes.Ldloc, lTb);
        E(Instruction.Create(OpCodes.Ldloc, lTb)); E(Instruction.Create(OpCodes.Callvirt, getTag)); E(Instruction.Create(OpCodes.Brtrue, skipTag));
        E(Instruction.Create(OpCodes.Ldloc, lTb)); E(Instruction.Create(OpCodes.Ldloc, lTb)); E(Instruction.Create(OpCodes.Callvirt, getText)); E(Instruction.Create(OpCodes.Callvirt, setTag));
        E(skipTag); E(Instruction.Create(OpCodes.Ldstr, "Game running")); E(Instruction.Create(OpCodes.Callvirt, setText));
        E(Instruction.Create(OpCodes.Br, leave1));
        // else if (tb != null && tb.Tag is string) { tb.Text = (string)tb.Tag; tb.Tag = null; }
        E(notRun); E(Instruction.Create(OpCodes.Brfalse, leave1));
        E(Instruction.Create(OpCodes.Ldloc, lTb)); E(Instruction.Create(OpCodes.Callvirt, getTag)); E(Instruction.Create(OpCodes.Isinst, mod.CorLibTypes.String.TypeDefOrRef)); E(Instruction.Create(OpCodes.Brfalse, leave1));
        E(Instruction.Create(OpCodes.Ldloc, lTb)); E(Instruction.Create(OpCodes.Ldloc, lTb)); E(Instruction.Create(OpCodes.Callvirt, getTag)); E(Instruction.Create(OpCodes.Castclass, mod.CorLibTypes.String.TypeDefOrRef)); E(Instruction.Create(OpCodes.Callvirt, setText));
        E(Instruction.Create(OpCodes.Ldloc, lTb)); E(Instruction.Create(OpCodes.Ldnull)); E(Instruction.Create(OpCodes.Callvirt, setTag));
        E(leave1);
        var hStart = Instruction.Create(OpCodes.Pop); var hLeave = Instruction.Create(OpCodes.Leave, end);
        E(hStart); E(hLeave); E(end);
        b.ExceptionHandlers.Add(new ExceptionHandler(ExceptionHandlerType.Catch) { TryStart = tryStart, TryEnd = hStart, HandlerStart = hStart, HandlerEnd = end, CatchType = exT });
        return m;
    }
}
