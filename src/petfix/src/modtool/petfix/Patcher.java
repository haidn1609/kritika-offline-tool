package modtool.petfix;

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

/** Mod "Fix pet": Patcher apply|revert|status <server.jar> <thư mục trạng thái> */
public final class Patcher {
   static final String FIXN = "org/jfzr/modfix/PetFix";
   static final String MAPD = "(Ljava/util/Map;Ljava/sql/Connection;Lorg/jfzr/feature/FeatureDb$InvRow;)Ljava/util/Map;";

   public static void main(String[] a) throws Exception {
      new JarHook(FIXN + ".class")
         .patch("org/jfzr/data/dao/PetPlus.class", Patcher::patchPetPlus)
         .patch("org/jfzr/data/dao/MountBridge.class", Patcher::patchMountBridge)
         .patch("org/jfzr/game/AbilitySystem.class", Patcher::patchAbility)
         .main(a);
   }

   /** PetPlus.decorate(item, conn, row): trước mọi ARETURN -> PetFix.events(kết quả, conn, row). */
   static byte[] patchPetPlus(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("decorate") || !m.desc.equals(MAPD) || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         for (AbstractInsnNode n = m.instructions.getFirst(); n != null; n = n.getNext()) {
            if (n.getOpcode() == Opcodes.ARETURN) {
               InsnList l = new InsnList();
               l.add(new VarInsnNode(Opcodes.ALOAD, 1));
               l.add(new VarInsnNode(Opcodes.ALOAD, 2));
               l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "events", MAPD, false));
               m.instructions.insertBefore(n, l);
               hits++;
            }
         }
         m.maxStack += 2;
      }

      if (hits < 1) {
         throw new IllegalStateException("PetPlus.decorate not found");
      }
      return write(cn);
   }

   static final String SCENED = "(Ljava/util/Map;Lorg/jfzr/game/GameContext;Lorg/jfzr/protocol/RoleBusinessFrames$Snapshot;Lorg/jfzr/protocol/RoleBusinessFrames$Scene;)V";

   /** MountBridge.scene(map, ctx, snap, scene): đầu hàm -> PetFix.serials(map, scene) (điền PetSerials cho client). */
   static byte[] patchMountBridge(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("scene") || !m.desc.equals(SCENED) || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         InsnList l = new InsnList();
         l.add(new VarInsnNode(Opcodes.ALOAD, 0));
         l.add(new VarInsnNode(Opcodes.ALOAD, 3));
         l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "serials",
            "(Ljava/util/Map;Lorg/jfzr/protocol/RoleBusinessFrames$Scene;)V", false));
         m.instructions.insert(l);
         m.maxStack = Math.max(m.maxStack, 2);
         hits++;
      }
      if (hits != 1) {
         throw new IllegalStateException("MountBridge.scene not found");
      }
      return write(cn);
   }

   static final String ROUTED = "(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Lorg/jfzr/protocol/Packet;)Z";
   static final String AFTERD = "(Lorg/jfzr/game/GameContext;Lorg/jfzr/session/Session;Lorg/jfzr/protocol/Packet;)V";

   /** AbilitySystem.afterPacket(ctx, session, packet): đầu hàm -> PetFix.afterPacket (gửi EventOption pet cho client). */
   static byte[] patchAbility(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (m.name.equals("route") && m.desc.equals(ROUTED) && (m.access & Opcodes.ACC_STATIC) != 0) {
            // if (PetFix.route(ctx, s, p)) return true;
            InsnList r = new InsnList();
            org.objectweb.asm.tree.LabelNode skip = new org.objectweb.asm.tree.LabelNode();
            r.add(new VarInsnNode(Opcodes.ALOAD, 0));
            r.add(new VarInsnNode(Opcodes.ALOAD, 1));
            r.add(new VarInsnNode(Opcodes.ALOAD, 2));
            r.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "route", ROUTED, false));
            r.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.IFEQ, skip));
            r.add(new org.objectweb.asm.tree.InsnNode(Opcodes.ICONST_1));
            r.add(new org.objectweb.asm.tree.InsnNode(Opcodes.IRETURN));
            r.add(skip);
            r.add(new org.objectweb.asm.tree.FrameNode(Opcodes.F_SAME, 0, null, 0, null));
            m.instructions.insert(r);
            m.maxStack = Math.max(m.maxStack, 3);
            hits += 10;
            continue;
         }
         if (!m.name.equals("afterPacket") || !m.desc.equals(AFTERD) || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         InsnList l = new InsnList();
         l.add(new VarInsnNode(Opcodes.ALOAD, 0));
         l.add(new VarInsnNode(Opcodes.ALOAD, 1));
         l.add(new VarInsnNode(Opcodes.ALOAD, 2));
         l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "afterPacket", AFTERD, false));
         m.instructions.insert(l);
         m.maxStack = Math.max(m.maxStack, 3);
         hits++;
      }
      if (hits != 11) {
         throw new IllegalStateException("AbilitySystem.afterPacket/route not found: " + hits);
      }
      return write(cn);
   }
}
