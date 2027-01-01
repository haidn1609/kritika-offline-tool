package modtool.invfix;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Vá server.jar cho mod "fix expand inventory".
 * Cách dùng: Patcher apply|revert|status <server.jar> <thư mục trạng thái>
 */
public final class Patcher {
   static final String GH = "org/jfzr/handler/GameHandler.class";
   static final String SYNC = "org/jfzr/protocol/InventoryCapacitySync.class";
   static final String FIX = "org/jfzr/modfix/InvFix.class";
   static final String FIXN = "org/jfzr/modfix/InvFix";

   public static void main(String[] a) throws Exception {
      if (a.length < 3) {
         System.err.println("usage: apply|revert|status <server.jar> <stateDir>");
         System.exit(2);
      }

      Path jar = Path.of(a[1]);
      Path state = Path.of(a[2]);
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

   static boolean isPatched(Path jar) throws IOException {
      try (ZipFile z = new ZipFile(jar.toFile())) {
         return z.getEntry(FIX) != null;
      }
   }

   static void apply(Path jar, Path state) throws Exception {
      if (isPatched(jar)) {
         System.out.println("already applied");
         return;
      }

      Map<String, byte[]> repl = new LinkedHashMap<>();
      try (ZipFile z = new ZipFile(jar.toFile())) {
         repl.put(GH, patchGameHandler(read(z, GH)));
         repl.put(SYNC, patchSync(read(z, SYNC)));
      }

      byte[] fix;
      try (InputStream in = Patcher.class.getResourceAsStream("/payload/InvFix.class")) {
         fix = in.readAllBytes();
      }

      repl.put(FIX, fix);
      Files.createDirectories(state);
      Path orig = state.resolve("orig.bin");
      Files.copy(jar, orig, StandardCopyOption.REPLACE_EXISTING);
      Path tmp = jar.resolveSibling(jar.getFileName() + ".invfix.tmp");
      rewrite(orig, tmp, repl);
      Files.move(tmp, jar, StandardCopyOption.REPLACE_EXISTING);
      Files.writeString(state.resolve("patched.md5"), md5(jar));
      System.out.println("applied");
   }

   static void revert(Path jar, Path state) throws Exception {
      if (!isPatched(jar)) {
         System.out.println("not applied");
         return;
      }

      Path orig = state.resolve("orig.bin");
      Path pm = state.resolve("patched.md5");
      if (Files.exists(orig) && Files.exists(pm) && Files.readString(pm).trim().equals(md5(jar))) {
         // Trả lại đúng từng byte của jar trước khi vá
         Files.copy(orig, jar, StandardCopyOption.REPLACE_EXISTING);
      } else {
         throw new IllegalStateException("server.jar changed since patch; cannot restore original bytes");
      }

      Files.deleteIfExists(orig);
      Files.deleteIfExists(pm);
      System.out.println("reverted");
   }

   /** Trong vòng lặp SelectPlayer: ctx.sendPacket(s, new Packet(63012, InventoryBuilder.build(...))) -> InvFix.selectTable(ctx, s, packet). */
   static byte[] patchGameHandler(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         for (AbstractInsnNode n = m.instructions.getFirst(); n != null; n = n.getNext()) {
            if (isCall(n, Opcodes.INVOKESTATIC, "org/jfzr/protocol/InventoryBuilder", "build", "(Ljava/lang/String;Ljava/lang/String;ILjava/util/List;I)[B")) {
               AbstractInsnNode p = next(n);
               AbstractInsnNode s = p == null ? null : next(p);
               if (isCall(p, Opcodes.INVOKESPECIAL, "org/jfzr/protocol/Packet", "<init>", "(I[B)V")
                  && isCall(s, Opcodes.INVOKEVIRTUAL, "org/jfzr/game/GameContext", "sendPacket", "(Lorg/jfzr/session/Session;Lorg/jfzr/protocol/Packet;)V")) {
                  m.instructions.set(s, new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "selectTable",
                     "(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Lorg/jfzr/protocol/Packet;)V", false));
                  hits++;
               }
            }
         }
      }

      if (hits != 1) {
         throw new IllegalStateException("GameHandler: expected 1 inventory table call site, found " + hits);
      }

      return write(cn);
   }

   /** Chèn InvFix.after(ctx, session) trước mọi RETURN của InventoryCapacitySync.publish(GameContext, Session). */
   static byte[] patchSync(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (m.name.equals("publish") && m.desc.equals("(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;)V")) {
            for (AbstractInsnNode n = m.instructions.getFirst(); n != null; n = n.getNext()) {
               if (n.getOpcode() == Opcodes.RETURN) {
                  InsnList l = new InsnList();
                  l.add(new VarInsnNode(Opcodes.ALOAD, 0));
                  l.add(new VarInsnNode(Opcodes.ALOAD, 1));
                  l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "after", "(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;)V", false));
                  m.instructions.insertBefore(n, l);
                  m.maxStack = Math.max(m.maxStack, 2);
                  hits++;
               }
            }
         }
      }

      if (hits < 1) {
         throw new IllegalStateException("InventoryCapacitySync.publish not found");
      }

      return write(cn);
   }

   static ClassNode node(byte[] b) {
      ClassNode cn = new ClassNode();
      new ClassReader(b).accept(cn, 0);
      return cn;
   }

   static byte[] write(ClassNode cn) {
      // Chỉ thay/chèn lệnh không đổi độ sâu stack tại các frame -> giữ nguyên frame, không cần COMPUTE_FRAMES
      ClassWriter w = new ClassWriter(0);
      cn.accept(w);
      return w.toByteArray();
   }

   static AbstractInsnNode next(AbstractInsnNode n) {
      AbstractInsnNode x = n.getNext();
      while (x != null && x.getOpcode() < 0) {
         x = x.getNext();
      }

      return x;
   }

   static boolean isCall(AbstractInsnNode n, int op, String owner, String name, String desc) {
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

   static void rewrite(Path src, Path dst, Map<String, byte[]> repl) throws IOException {
      Map<String, byte[]> left = new LinkedHashMap<>(repl);
      try (ZipFile z = new ZipFile(src.toFile());
           ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(dst))) {
         Enumeration<? extends ZipEntry> en = z.entries();
         while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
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
            ZipEntry ne = new ZipEntry(e.getKey());
            out.putNextEntry(ne);
            out.write(e.getValue());
            out.closeEntry();
         }
      }
   }

   static String md5(Path p) throws Exception {
      MessageDigest d = MessageDigest.getInstance("MD5");
      return HexFormat.of().formatHex(d.digest(Files.readAllBytes(p)));
   }
}
