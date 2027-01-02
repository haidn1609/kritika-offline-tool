package modtool.cardfix;

import static modtool.jarhook.JarHook.node;
import static modtool.jarhook.JarHook.write;

import modtool.jarhook.JarHook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Mod "Fix open card": Patcher apply|revert|status <server.jar> <thư mục trạng thái>
 * CardActions.open(Connection, long, Map): registered(conn, acc, map) -> CardFix.withPending(registered(...), conn, acc, pendingList)
 */
public final class Patcher {
   static final String FIX = "org/jfzr/data/dao/CardFix";
   static final String OWNER = "org/jfzr/data/dao/CardActions";

   public static void main(String[] a) throws Exception {
      new JarHook(FIX + ".class").patch(OWNER + ".class", Patcher::patch).main(a);
   }

   static byte[] patch(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("open") || !m.desc.equals("(Ljava/sql/Connection;JLjava/util/Map;)[B") || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         for (AbstractInsnNode n = m.instructions.getFirst(); n != null; n = n.getNext()) {
            if (n instanceof MethodInsnNode mi && mi.getOpcode() == Opcodes.INVOKESTATIC && mi.owner.equals(OWNER)
                  && mi.name.equals("registered") && mi.desc.equals("(Ljava/sql/Connection;JLjava/util/Map;)Ljava/util/Map;")) {
               InsnList r = new InsnList();
               r.add(new VarInsnNode(Opcodes.ALOAD, 0));
               r.add(new VarInsnNode(Opcodes.LLOAD, 1));
               r.add(new VarInsnNode(Opcodes.ALOAD, 4));
               r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIX, "withPending",
                     "(Ljava/util/Map;Ljava/sql/Connection;JLjava/util/List;)Ljava/util/Map;", false));
               m.instructions.insert(mi, r);
               m.maxStack = Math.max(m.maxStack, 8);
               hits++;
            }
         }
      }
      if (hits != 1) {
         throw new IllegalStateException("CardActions.open registered() call not found: " + hits);
      }
      return write(cn);
   }
}
