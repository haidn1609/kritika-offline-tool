package modtool.jarhook;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

/**
 * Khung vá server.jar dùng chung cho các mod hook (invfix, petfix...).
 * - apply: sửa một số class + thêm class payload; lưu bản gốc từng class vào thư mục trạng thái.
 * - revert: nếu jar chưa bị ai sửa thêm -> trả lại nguyên file (đúng từng byte);
 *           nếu mod khác đã vá chồng -> chỉ trả lại các class của mod này (không đụng class mod khác).
 * Cách dùng: Main apply|revert|status <server.jar> <thư mục trạng thái>
 */
public final class JarHook {
   private final String marker;                                   // class payload đánh dấu đã vá
   private final Map<String, UnaryOperator<byte[]>> patches = new LinkedHashMap<>();
   private final List<String> payload = new ArrayList<>();         // các entry thêm vào jar, danh sách ở /payload/list.txt

   public JarHook(String marker) throws IOException {
      this.marker = marker;
      try (InputStream in = JarHook.class.getResourceAsStream("/payload/list.txt")) {
         for (String l : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\R")) {
            if (!l.isBlank()) payload.add(l.trim());
         }
      }
      if (!payload.contains(marker)) throw new IllegalStateException("marker not in payload: " + marker);
   }

   public JarHook patch(String entry, UnaryOperator<byte[]> fn) {
      patches.put(entry, fn);
      return this;
   }

   public void main(String[] a) throws Exception {
      if (a.length < 3) {
         System.err.println("usage: apply|revert|status <server.jar> <stateDir>");
         System.exit(2);
      }

      Path jar = Path.of(a[1]), state = Path.of(a[2]);
      switch (a[0]) {
         case "status" -> System.out.println(isPatched(jar) ? "applied" : "not applied");
         case "apply" -> apply(jar, state);
         case "revert" -> revert(jar, state);
         default -> {
            System.err.println("unknown command " + a[0]);
            System.exit(2);
         }
      }
   }

   boolean isPatched(Path jar) throws IOException {
      try (ZipFile z = new ZipFile(jar.toFile())) {
         return z.getEntry(marker) != null;
      }
   }

   void apply(Path jar, Path state) throws Exception {
      if (isPatched(jar)) {
         System.out.println("already applied");
         return;
      }

      Map<String, byte[]> repl = new LinkedHashMap<>();
      Path ent = state.resolve("entries");
      deleteTree(state);
      Files.createDirectories(ent);
      try (ZipFile z = new ZipFile(jar.toFile())) {
         for (Map.Entry<String, UnaryOperator<byte[]>> p : patches.entrySet()) {
            byte[] orig = read(z, p.getKey());
            byte[] neu = p.getValue().apply(orig);
            repl.put(p.getKey(), neu);
            Path o = ent.resolve(p.getKey() + ".orig"), n = ent.resolve(p.getKey() + ".new");
            Files.createDirectories(o.getParent());
            Files.write(o, orig);
            Files.write(n, neu);
         }
      }

      for (String e : payload) {
         try (InputStream in = JarHook.class.getResourceAsStream("/payload/" + e)) {
            repl.put(e, in.readAllBytes());
         }
      }

      Files.writeString(state.resolve("added.txt"), String.join("\n", payload));
      Files.copy(jar, state.resolve("orig.bin"), StandardCopyOption.REPLACE_EXISTING);
      rewrite(jar, repl, List.of());
      Files.writeString(state.resolve("patched.md5"), md5(jar));
      System.out.println("applied");
   }

   void revert(Path jar, Path state) throws Exception {
      if (!isPatched(jar)) {
         System.out.println("not applied");
         return;
      }

      Path orig = state.resolve("orig.bin"), pm = state.resolve("patched.md5");
      if (Files.exists(orig) && Files.exists(pm) && Files.readString(pm).trim().equals(md5(jar))) {
         Files.copy(orig, jar, StandardCopyOption.REPLACE_EXISTING);   // trả lại đúng từng byte
      } else {
         // jar đã bị mod khác vá thêm: chỉ trả lại class của mod này
         Map<String, byte[]> repl = new LinkedHashMap<>();
         Path ent = state.resolve("entries");
         // duyệt theo các class đã lưu lúc vá (bản mod cũ có thể vá ít/khác class so với bản hiện tại)
         List<String> saved = new java.util.ArrayList<>();
         if (Files.isDirectory(ent)) {
            try (var w = Files.walk(ent)) {
               w.filter(f -> f.toString().endsWith(".orig"))
                  .forEach(f -> { String r = ent.relativize(f).toString().replace('\\', '/'); saved.add(r.substring(0, r.length() - 5)); });
            }
         }
         if (saved.isEmpty()) saved.addAll(patches.keySet());
         try (ZipFile z = new ZipFile(jar.toFile())) {
            for (String e : saved) {
               Path o = ent.resolve(e + ".orig"), n = ent.resolve(e + ".new");
               if (!Files.exists(o) || !Files.exists(n)) {
                  throw new IllegalStateException("Missing saved original for " + e);
               }
               byte[] cur = read(z, e);
               if (!java.util.Arrays.equals(cur, Files.readAllBytes(n))) {
                  throw new IllegalStateException(e + " was changed by another patch; cannot revert safely");
               }
               repl.put(e, Files.readAllBytes(o));
            }
         }
         Path added = state.resolve("added.txt");
         rewrite(jar, repl, Files.exists(added) ? Files.readAllLines(added).stream().filter(s -> !s.isBlank()).toList() : payload);
      }

      deleteTree(state);
      System.out.println("reverted");
   }

   static void rewrite(Path jar, Map<String, byte[]> repl, List<String> remove) throws IOException {
      Path tmp = jar.resolveSibling(jar.getFileName() + ".hook.tmp");
      Map<String, byte[]> left = new LinkedHashMap<>(repl);
      try (ZipFile z = new ZipFile(jar.toFile());
           ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(tmp))) {
         Enumeration<? extends ZipEntry> en = z.entries();
         while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            if (remove.contains(e.getName())) {
               continue;
            }
            byte[] data = left.remove(e.getName());
            if (data == null) {
               try (InputStream in = z.getInputStream(e)) {
                  data = in.readAllBytes();
               }
            }
            ZipEntry ne = new ZipEntry(e.getName());
            ne.setTime(e.getTime());
            out.putNextEntry(ne);
            out.write(data);
            out.closeEntry();
         }
         for (Map.Entry<String, byte[]> e : left.entrySet()) {
            out.putNextEntry(new ZipEntry(e.getKey()));
            out.write(e.getValue());
            out.closeEntry();
         }
      }
      Files.move(tmp, jar, StandardCopyOption.REPLACE_EXISTING);
   }

   // ---- tiện ích ASM ----
   public static ClassNode node(byte[] b) {
      ClassNode cn = new ClassNode();
      new ClassReader(b).accept(cn, 0);
      return cn;
   }

   /** Chỉ chèn/thay lệnh không đổi stack tại các frame -> giữ nguyên frame, không cần COMPUTE_FRAMES. */
   public static byte[] write(ClassNode cn) {
      ClassWriter w = new ClassWriter(0);
      cn.accept(w);
      return w.toByteArray();
   }

   public static AbstractInsnNode next(AbstractInsnNode n) {
      AbstractInsnNode x = n.getNext();
      while (x != null && x.getOpcode() < 0) {
         x = x.getNext();
      }
      return x;
   }

   public static boolean isCall(AbstractInsnNode n, int op, String owner, String name, String desc) {
      return n instanceof MethodInsnNode mi && mi.getOpcode() == op && mi.owner.equals(owner) && mi.name.equals(name) && mi.desc.equals(desc);
   }

   static byte[] read(ZipFile z, String name) throws IOException {
      ZipEntry e = z.getEntry(name);
      if (e == null) {
         throw new IllegalStateException("missing " + name);
      }
      try (InputStream in = z.getInputStream(e)) {
         return in.readAllBytes();
      }
   }

   static void deleteTree(Path p) throws IOException {
      if (!Files.exists(p)) {
         return;
      }
      try (var s = Files.walk(p)) {
         for (Path x : s.sorted(java.util.Comparator.reverseOrder()).toList()) {
            Files.delete(x);
         }
      }
   }

   static String md5(Path p) throws Exception {
      return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(Files.readAllBytes(p)));
   }
}
