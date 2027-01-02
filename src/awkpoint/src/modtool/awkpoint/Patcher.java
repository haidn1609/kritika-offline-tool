package modtool.awkpoint;

import static modtool.jarhook.JarHook.node;
import static modtool.jarhook.JarHook.write;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import modtool.jarhook.JarHook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Mod "Fix add skill point awk": Patcher apply|revert|status <server.jar> <thư mục trạng thái>
 * - server.jar: AwakeningChoice.check bỏ qua kiểm tra chọn nhánh.
 * - Resource/AppleMain/UI2/SkillPopup.swf: bỏ khoá X của nhánh còn lại (isLearnIncompatibleSkill + bảng cặp a0..aN).
 */
public final class Patcher {
   static final String FIXN = "org/jfzr/modfix/AwkPoint";
   static final HexFormat HEX = HexFormat.of();
   /** Push r2,'isLearnIncompatibleSkill',true -> false */
   static final byte[] A0 = HEX.parseHex("960700040209570105014f99"), A1 = HEX.parseHex("960700040209570105004f99");
   /** bảng cặp: currentLevel > 0 -> currentLevel > 2147483647 (không bao giờ ghi nhận nhánh đã chọn) */
   static final byte[] B0 = HEX.parseHex("63757272656e744c6576656c004e96050007000000006712119d");
   static final byte[] B1 = HEX.parseHex("63757272656e744c6576656c004e96050007ffffff7f6712119d");

   public static void main(String[] a) throws Exception {
      JarHook h = new JarHook(FIXN + ".class").patch("org/jfzr/data/dao/AwakeningChoice.class", Patcher::patchChoice);
      h.main(a);
      if (a.length >= 3 && (a[0].equals("apply") || a[0].equals("revert"))) {
         Path jar = Path.of(a[1]).toAbsolutePath();
         Path swf = jar.getParent().getParent().getParent().getParent().resolve("Resource/AppleMain/UI2/SkillPopup.swf");
         Path st = Path.of(a[2]).toAbsolutePath().getParent().resolve("swf");
         if (a[0].equals("apply")) {
            swfApply(swf, st);
         } else {
            swfRevert(swf, st);
         }
      }
   }

   /** AwakeningChoice.check(Map, Map): đầu hàm -> if (AwkPoint.allowBoth()) return; */
   static byte[] patchChoice(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("check") || !m.desc.equals("(Ljava/util/Map;Ljava/util/Map;)V") || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         InsnList r = new InsnList();
         LabelNode skip = new LabelNode();
         r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "allowBoth", "()Z", false));
         r.add(new JumpInsnNode(Opcodes.IFEQ, skip));
         r.add(new InsnNode(Opcodes.RETURN));
         r.add(skip);
         r.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
         m.instructions.insert(r);
         m.maxStack = Math.max(m.maxStack, 1);
         hits++;
      }
      if (hits != 1) {
         throw new IllegalStateException("AwakeningChoice.check not found");
      }
      return write(cn);
   }

   // ---------------- SkillPopup.swf ----------------

   static void swfApply(Path swf, Path st) throws Exception {
      if (!Files.exists(swf)) {
         System.out.println("swf: SkillPopup.swf not found, skipped");
         return;
      }
      byte[] file = Files.readAllBytes(swf);
      byte[] body = body(file);
      if (count(body, A1) == 1 && count(body, B1) == 1) {
         System.out.println("swf: already patched");
         return;
      }
      if (count(body, A0) != 1 || count(body, B0) != 1) {
         System.out.println("swf: unknown SkillPopup.swf version, skipped");
         return;
      }
      replace(body, A0, A1);
      replace(body, B0, B1);
      byte[] out = pack(file, body);
      Files.createDirectories(st);
      Files.write(st.resolve("SkillPopup.swf.orig"), file);
      Files.write(swf, out);
      Files.writeString(st.resolve("patched.md5"), md5(out));
      System.out.println("swf: patched");
   }

   static void swfRevert(Path swf, Path st) throws Exception {
      if (!Files.exists(swf)) {
         return;
      }
      byte[] file = Files.readAllBytes(swf);
      Path orig = st.resolve("SkillPopup.swf.orig"), pm = st.resolve("patched.md5");
      if (Files.exists(orig) && Files.exists(pm) && Files.readString(pm).trim().equals(md5(file))) {
         Files.write(swf, Files.readAllBytes(orig));   // trả lại đúng từng byte
         System.out.println("swf: restored");
      } else {
         byte[] body = body(file);
         if (count(body, A1) == 1 || count(body, B1) == 1) {
            if (count(body, A1) == 1) {
               replace(body, A1, A0);
            }
            if (count(body, B1) == 1) {
               replace(body, B1, B0);
            }
            Files.write(swf, pack(file, body));
            System.out.println("swf: unpatched");
         }
      }
      Files.deleteIfExists(orig);
      Files.deleteIfExists(pm);
   }

   static byte[] body(byte[] f) throws Exception {
      if (f[0] == 'F') {
         byte[] b = new byte[f.length - 8];
         System.arraycopy(f, 8, b, 0, b.length);
         return b;
      }
      if (f[0] != 'C') {
         throw new IllegalStateException("not a SWF");
      }
      int len = ByteBuffer.wrap(f, 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() - 8;
      Inflater inf = new Inflater();
      inf.setInput(f, 8, f.length - 8);
      byte[] b = new byte[len];
      int n = 0;
      while (n < len && !inf.finished()) {
         n += inf.inflate(b, n, len - n);
      }
      inf.end();
      if (n != len) {
         throw new IllegalStateException("bad SWF length");
      }
      return b;
   }

   static byte[] pack(byte[] orig, byte[] body) {
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      o.write(orig, 0, 4);
      o.writeBytes(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(body.length + 8).array());
      if (orig[0] == 'F') {
         o.writeBytes(body);
      } else {
         Deflater d = new Deflater(9);
         d.setInput(body);
         d.finish();
         byte[] buf = new byte[65536];
         while (!d.finished()) {
            int n = d.deflate(buf);
            o.write(buf, 0, n);
         }
         d.end();
      }
      return o.toByteArray();
   }

   static int count(byte[] b, byte[] p) {
      int c = 0;
      for (int i = indexOf(b, p, 0); i >= 0; i = indexOf(b, p, i + 1)) {
         c++;
      }
      return c;
   }

   static int indexOf(byte[] b, byte[] p, int from) {
      outer:
      for (int i = from; i <= b.length - p.length; i++) {
         for (int j = 0; j < p.length; j++) {
            if (b[i + j] != p[j]) {
               continue outer;
            }
         }
         return i;
      }
      return -1;
   }

   static void replace(byte[] b, byte[] from, byte[] to) {
      int i = indexOf(b, from, 0);
      System.arraycopy(to, 0, b, i, to.length);
   }

   static String md5(byte[] b) throws Exception {
      return HEX.formatHex(MessageDigest.getInstance("MD5").digest(b));
   }
}
