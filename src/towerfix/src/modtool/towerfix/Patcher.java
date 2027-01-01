package modtool.towerfix;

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

/** Mod "Fix tower reward": Patcher apply|revert|status <server.jar> <thư mục trạng thái> */
public final class Patcher {
   static final String FIXN = "org/jfzr/protocol/TowerFix";
   static final String FLOW = "org/jfzr/game/TowerFlow";

   public static void main(String[] a) throws Exception {
      new JarHook(FIXN + ".class").patch(FLOW + ".class", Patcher::patchFlow).main(a);
   }

   /** TowerFlow.handle(gh, ctx, s, p): đầu hàm -> if (TowerFix.handle(ctx, s, p)) return true; */
   static byte[] patchFlow(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("handle")
            || !m.desc.equals("(Lorg/jfzr/handler/GameHandler;Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Lorg/jfzr/protocol/Packet;)Z")
            || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         InsnList r = new InsnList();
         LabelNode skip = new LabelNode();
         r.add(new VarInsnNode(Opcodes.ALOAD, 1));
         r.add(new VarInsnNode(Opcodes.ALOAD, 2));
         r.add(new VarInsnNode(Opcodes.ALOAD, 3));
         r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "handle",
            "(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Lorg/jfzr/protocol/Packet;)Z", false));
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
         throw new IllegalStateException("TowerFlow.handle not found");
      }
      return write(cn);
   }
}
