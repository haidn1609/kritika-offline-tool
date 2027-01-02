package modtool.invfix;

import static modtool.jarhook.JarHook.isCall;
import static modtool.jarhook.JarHook.next;
import static modtool.jarhook.JarHook.node;
import static modtool.jarhook.JarHook.write;

import modtool.jarhook.JarHook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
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
         .patch("org/jfzr/data/dao/InventoryCapacityDao.class", Patcher::patchCapacity)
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


   /** InventoryCapacityDao.capacity(conn, id, tab): đầu hàm -> if (InvFix.avatarTab(tab)) return InvFix.slots(conn, id) (= 320); */
   static byte[] patchCapacity(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("capacity") || !m.desc.equals("(Ljava/sql/Connection;JI)I") || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         InsnList r = new InsnList();
         LabelNode skip = new LabelNode();
         r.add(new VarInsnNode(Opcodes.ILOAD, 3));
         r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "avatarTab", "(I)Z", false));
         r.add(new JumpInsnNode(Opcodes.IFEQ, skip));
         r.add(new VarInsnNode(Opcodes.ALOAD, 0));
         r.add(new VarInsnNode(Opcodes.LLOAD, 1));
         r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "slots", "(Ljava/sql/Connection;J)I", false));
         r.add(new InsnNode(Opcodes.IRETURN));
         r.add(skip);
         r.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
         m.instructions.insert(r);
         m.maxStack = Math.max(m.maxStack, 3);
         hits++;
      }
      if (hits != 1) {
         throw new IllegalStateException("InventoryCapacityDao.capacity not found");
      }
      return write(cn);
   }
}
