package modtool.questfix;

import static modtool.jarhook.JarHook.node;
import static modtool.jarhook.JarHook.write;

import modtool.jarhook.JarHook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Mod "Fix crash main quest": Patcher apply|revert|status <server.jar> <thư mục trạng thái>
 * ExpReportCodec.encode(long): đầu hàm -> exp = QuestFix.clamp(exp);
 */
public final class Patcher {
   static final String FIX = "org/jfzr/modfix/QuestFix";

   public static void main(String[] a) throws Exception {
      new JarHook(FIX + ".class").patch("org/jfzr/protocol/ExpReportCodec.class", Patcher::patch).main(a);
   }

   static byte[] patch(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("encode") || !m.desc.equals("(J)Ljava/lang/String;") || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         InsnList r = new InsnList();
         r.add(new VarInsnNode(Opcodes.LLOAD, 0));
         r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIX, "clamp", "(J)J", false));
         r.add(new VarInsnNode(Opcodes.LSTORE, 0));
         m.instructions.insert(r);
         m.maxStack = Math.max(m.maxStack, 2);
         hits++;
      }
      if (hits != 1) {
         throw new IllegalStateException("ExpReportCodec.encode not found");
      }
      return write(cn);
   }
}
