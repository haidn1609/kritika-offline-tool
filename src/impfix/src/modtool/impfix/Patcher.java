package modtool.impfix;

import static modtool.jarhook.JarHook.node;
import static modtool.jarhook.JarHook.write;

import modtool.jarhook.JarHook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Mod "Fix use imprint item": Patcher apply|revert|status <server.jar> <thư mục trạng thái>
 * Vá org/jfzr/feature/Use75:
 *  - find: effects.contains(x) -> ImpFix.contains(effects, x)   (nhận ADD_IMPRINTING_COIN)
 *  - apply: đầu hàm -> if (ImpFix.handles(effect)) return ImpFix.apply(conn, ctx, s, hit.use(), after);
 *  - use: đầu hàm -> ImpFix.owner(ctx, s);
 */
public final class Patcher {
   static final String FIX = "org/jfzr/feature/ImpFix";
   static final String APPLY = "(Ljava/sql/Connection;Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Lorg/jfzr/feature/Use75$Hit;Ljava/lang/String;JLjava/lang/String;Ljava/util/List;)Ljava/lang/String;";

   public static void main(String[] a) throws Exception {
      new JarHook(FIX + ".class").patch("org/jfzr/feature/Use75.class", Patcher::patch).main(a);
   }

   static MethodNode method(ClassNode cn, String name, String desc) {
      for (MethodNode m : cn.methods) {
         if (m.name.equals(name) && m.desc.equals(desc) && (m.access & Opcodes.ACC_STATIC) != 0) {
            return m;
         }
      }
      throw new IllegalStateException("Use75." + name + " not found");
   }

   static byte[] patch(byte[] b) {
      ClassNode cn = node(b);

      // 1) find: GETSTATIC Use75.effects ... INVOKEINTERFACE Set.contains
      MethodNode find = method(cn, "find", "(Ljava/sql/Connection;JII)Lorg/jfzr/feature/Use75$Hit;");
      boolean seen = false;
      int hits = 0;
      for (AbstractInsnNode n = find.instructions.getFirst(); n != null; n = n.getNext()) {
         if (n instanceof FieldInsnNode f && f.getOpcode() == Opcodes.GETSTATIC && f.name.equals("effects")) {
            seen = true;
         } else if (seen && n instanceof MethodInsnNode m && m.getOpcode() == Opcodes.INVOKEINTERFACE
               && m.owner.equals("java/util/Set") && m.name.equals("contains")) {
            find.instructions.set(m, new MethodInsnNode(Opcodes.INVOKESTATIC, FIX, "contains", "(Ljava/util/Set;Ljava/lang/Object;)Z", false));
            hits++;
            break;
         }
      }
      if (hits != 1) {
         throw new IllegalStateException("Use75.find effects.contains not found");
      }

      // 2) apply
      MethodNode apply = method(cn, "apply", APPLY);
      InsnList r = new InsnList();
      LabelNode skip = new LabelNode();
      r.add(new VarInsnNode(Opcodes.ALOAD, 4));
      r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIX, "handles", "(Ljava/lang/String;)Z", false));
      r.add(new JumpInsnNode(Opcodes.IFEQ, skip));
      r.add(new VarInsnNode(Opcodes.ALOAD, 0));
      r.add(new VarInsnNode(Opcodes.ALOAD, 1));
      r.add(new VarInsnNode(Opcodes.ALOAD, 2));
      r.add(new VarInsnNode(Opcodes.ALOAD, 3));
      r.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "org/jfzr/feature/Use75$Hit", "use", "()Lorg/jfzr/data/dao/QuestRulesDao$Value;", false));
      r.add(new VarInsnNode(Opcodes.ALOAD, 8));
      r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIX, "apply",
            "(Ljava/sql/Connection;Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Lorg/jfzr/data/dao/QuestRulesDao$Value;Ljava/util/List;)Ljava/lang/String;", false));
      r.add(new InsnNode(Opcodes.ARETURN));
      r.add(skip);
      r.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
      apply.instructions.insert(r);
      apply.maxStack = Math.max(apply.maxStack, 5);

      // 3) use
      MethodNode use = method(cn, "use", "(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;II)Lorg/jfzr/data/dao/ConsumableUseDao$Outcome;");
      InsnList u = new InsnList();
      u.add(new VarInsnNode(Opcodes.ALOAD, 0));
      u.add(new VarInsnNode(Opcodes.ALOAD, 1));
      u.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIX, "owner", "(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;)V", false));
      use.instructions.insert(u);
      use.maxStack = Math.max(use.maxStack, 2);
      return write(cn);
   }
}
