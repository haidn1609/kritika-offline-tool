package modtool.essfix;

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

/**
 * Mod "Fix essence": Patcher apply|revert|status <server.jar> <thư mục trạng thái>
 * NativeAction.gear(ctx, s, p): đầu hàm -> if (EssFix.enchant(ctx, s, p)) return;
 * Engraving.render(Map, Connection, long): trước mỗi ARETURN -> EssFix.extend(map)
 * PackageUseCodec.request(byte[]): đầu hàm -> return EssFix.request(b);
 */
public final class Patcher {
   static final String FIX = "org/jfzr/data/dao/EssFix";

   public static void main(String[] a) throws Exception {
      new JarHook(FIX + ".class")
            .patch("org/jfzr/data/dao/NativeAction.class", Patcher::gear)
            .patch("org/jfzr/protocol/PackageUseCodec.class", Patcher::request)
            .patch("org/jfzr/data/dao/Engraving.class", Patcher::render)
            .main(a);
   }

   static MethodNode find(ClassNode cn, String name, String desc) {
      MethodNode hit = null;
      for (MethodNode m : cn.methods) {
         if (m.name.equals(name) && m.desc.equals(desc) && (m.access & Opcodes.ACC_STATIC) != 0) {
            if (hit != null) {
               throw new IllegalStateException(name + " trùng");
            }
            hit = m;
         }
      }
      if (hit == null) {
         throw new IllegalStateException(name + " not found");
      }
      return hit;
   }

   static byte[] gear(byte[] b) {
      ClassNode cn = node(b);
      MethodNode m = find(cn, "gear", "(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Lorg/jfzr/protocol/Packet;)V");
      InsnList r = new InsnList();
      LabelNode skip = new LabelNode();
      r.add(new VarInsnNode(Opcodes.ALOAD, 0));
      r.add(new VarInsnNode(Opcodes.ALOAD, 1));
      r.add(new VarInsnNode(Opcodes.ALOAD, 2));
      r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIX, "enchant",
            "(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Lorg/jfzr/protocol/Packet;)Z", false));
      r.add(new JumpInsnNode(Opcodes.IFEQ, skip));
      r.add(new InsnNode(Opcodes.RETURN));
      r.add(skip);
      r.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
      m.instructions.insert(r);
      m.maxStack = Math.max(m.maxStack, 3);
      return write(cn);
   }

   static byte[] render(byte[] b) {
      ClassNode cn = node(b);
      MethodNode m = find(cn, "render", "(Ljava/util/Map;Ljava/sql/Connection;J)Ljava/util/Map;");
      int hits = 0;
      for (org.objectweb.asm.tree.AbstractInsnNode n : m.instructions.toArray()) {
         if (n.getOpcode() == Opcodes.ARETURN) {
            m.instructions.insertBefore(n, new MethodInsnNode(Opcodes.INVOKESTATIC, FIX, "extend",
                  "(Ljava/util/Map;)Ljava/util/Map;", false));
            hits++;
         }
      }
      if (hits == 0) {
         throw new IllegalStateException("Engraving.render không có ARETURN");
      }
      return write(cn);
   }

   static byte[] request(byte[] b) {
      ClassNode cn = node(b);
      MethodNode m = find(cn, "request", "([B)Lorg/jfzr/protocol/PackageUseCodec$Request;");
      InsnList r = new InsnList();
      r.add(new VarInsnNode(Opcodes.ALOAD, 0));
      r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIX, "request",
            "([B)Lorg/jfzr/protocol/PackageUseCodec$Request;", false));
      r.add(new InsnNode(Opcodes.ARETURN));
      r.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
      m.instructions.insert(r);
      m.maxStack = Math.max(m.maxStack, 1);
      return write(cn);
   }
}
