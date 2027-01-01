package modtool.awkfix;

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

/** Mod "Fix awk": Patcher apply|revert|status <server.jar> <thư mục trạng thái> */
public final class Patcher {
   static final String FIXN = "org/jfzr/data/dao/AwkFix";
   static final String GUIDE = "org/jfzr/data/dao/OvercomeGuide";
   static final String ARGS = "(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Lorg/jfzr/protocol/Packet;";

   public static void main(String[] a) throws Exception {
      new JarHook(FIXN + ".class")
         .patch(GUIDE + ".class", Patcher::patchGuide)
         .patch("org/jfzr/data/dao/Growth.class", Patcher::patchGrowth)
         .main(a);
   }

   /** OvercomeGuide.handle(ctx, s, p, gh): đầu hàm -> if (AwkFix.handle(ctx, s, p)) return true; */
   static byte[] patchGuide(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("handle") || !m.desc.equals(ARGS + "Lorg/jfzr/handler/GameHandler;)Z") || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         InsnList r = new InsnList();
         LabelNode skip = new LabelNode();
         r.add(new VarInsnNode(Opcodes.ALOAD, 0));
         r.add(new VarInsnNode(Opcodes.ALOAD, 1));
         r.add(new VarInsnNode(Opcodes.ALOAD, 2));
         r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "handle", ARGS + ")Z", false));
         r.add(new JumpInsnNode(Opcodes.IFEQ, skip));
         r.add(new InsnNode(Opcodes.ICONST_1));
         r.add(new InsnNode(Opcodes.IRETURN));
         r.add(skip);
         r.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
         m.instructions.insert(r);
         m.maxStack = Math.max(m.maxStack, 3);
         hits++;
      }
      if (hits != 1) {
         throw new IllegalStateException("OvercomeGuide.handle not found");
      }
      return write(cn);
   }

   /** Growth.notifyReward(ctx, s, quest): đầu hàm -> AwkFix.beginReward(s); trước mỗi RETURN -> AwkFix.afterReward(ctx, s, quest). */
   static byte[] patchGrowth(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("notifyReward") || !m.desc.equals("(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Ljava/lang/String;)V")
            || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         for (org.objectweb.asm.tree.AbstractInsnNode n : m.instructions.toArray()) {
            if (n.getOpcode() != Opcodes.RETURN) {
               continue;
            }
            InsnList r = new InsnList();
            r.add(new VarInsnNode(Opcodes.ALOAD, 0));
            r.add(new VarInsnNode(Opcodes.ALOAD, 1));
            r.add(new VarInsnNode(Opcodes.ALOAD, 2));
            r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "afterReward",
               "(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Ljava/lang/String;)V", false));
            m.instructions.insertBefore(n, r);
            hits++;
         }
         // đầu hàm: AwkFix.beginReward(s)
         InsnList b0 = new InsnList();
         b0.add(new VarInsnNode(Opcodes.ALOAD, 1));
         b0.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "beginReward", "(Lorg/jfzr/session/Session;)V", false));
         m.instructions.insert(b0);
         m.maxStack = Math.max(m.maxStack, 3);
      }
      if (hits < 1) {
         throw new IllegalStateException("Growth.notifyReward not found");
      }
      // Growth.send(ctx, s, type, value, old): đầu hàm -> AwkFix.state(s, type, value)
      int sends = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("send") || !m.desc.equals("(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;IJJ)V")
            || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         InsnList r = new InsnList();
         r.add(new VarInsnNode(Opcodes.ALOAD, 1));
         r.add(new VarInsnNode(Opcodes.ILOAD, 2));
         r.add(new VarInsnNode(Opcodes.LLOAD, 3));
         r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "state", "(Lorg/jfzr/session/Session;IJ)V", false));
         m.instructions.insert(r);
         m.maxStack = Math.max(m.maxStack, 4);
         sends++;
      }
      if (sends != 1) {
         throw new IllegalStateException("Growth.send not found");
      }
      return write(cn);
   }
}
