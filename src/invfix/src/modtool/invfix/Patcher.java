package modtool.invfix;

import static modtool.jarhook.JarHook.isCall;
import static modtool.jarhook.JarHook.next;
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

/** Mod "Fix expand inventory": Patcher apply|revert|status <server.jar> <thư mục trạng thái> */
public final class Patcher {
   static final String FIXN = "org/jfzr/modfix/InvFix";

   public static void main(String[] a) throws Exception {
      new JarHook(FIXN + ".class")
         .patch("org/jfzr/handler/GameHandler.class", Patcher::patchGameHandler)
         .patch("org/jfzr/protocol/InventoryCapacitySync.class", Patcher::patchSync)
         .main(a);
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

}
