package modtool.classfix;

import static modtool.jarhook.JarHook.node;
import static modtool.jarhook.JarHook.write;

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
import org.objectweb.asm.tree.VarInsnNode;

/** Mod "Fix class changer": Patcher apply|revert|status <server.jar> <thư mục trạng thái> */
public final class Patcher {
   static final String FIXN = "org/jfzr/modfix/ClassFix";
   static final String DAO = "org/jfzr/data/dao/CharacterPromotionDao";

   public static void main(String[] a) throws Exception {
      new JarHook(FIXN + ".class")
         .patch(DAO + ".class", Patcher::patchDao)
         .main(a);
   }

   /** summonAllowed(stage, npc, trainer): đầu hàm -> if (ClassFix.allowed(this, stage, npc, trainer)) return true; */
   static byte[] patchDao(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      String sd = "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z";
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("summonAllowed") || !m.desc.equals(sd) || (m.access & Opcodes.ACC_STATIC) != 0) {
            continue;
         }
         InsnList r = new InsnList();
         LabelNode skip = new LabelNode();
         r.add(new VarInsnNode(Opcodes.ALOAD, 0));
         r.add(new VarInsnNode(Opcodes.ALOAD, 1));
         r.add(new VarInsnNode(Opcodes.ALOAD, 2));
         r.add(new VarInsnNode(Opcodes.ALOAD, 3));
         r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "allowed", "(L" + DAO + ";Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z", false));
         r.add(new JumpInsnNode(Opcodes.IFEQ, skip));
         r.add(new InsnNode(Opcodes.ICONST_1));
         r.add(new InsnNode(Opcodes.IRETURN));
         r.add(skip);
         r.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
         m.instructions.insert(r);
         m.maxStack = Math.max(m.maxStack, 4);
         hits++;
      }
      if (hits != 1) {
         throw new IllegalStateException("CharacterPromotionDao.summonAllowed not found");
      }
      return write(cn);
   }
}
