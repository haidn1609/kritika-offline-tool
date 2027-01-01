package modtool.cogwheel;

import static modtool.jarhook.JarHook.node;
import static modtool.jarhook.JarHook.write;

import modtool.jarhook.JarHook;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Mod "Cogwheel's Gear Labyrinth": Patcher apply|revert|status <server.jar> <thư mục trạng thái> */
public final class Patcher {
   static final String FIXN = "org/jfzr/modfix/CogFix";
   static final String SESSION = "Lorg/jfzr/session/Session;";
   static final String SELD = "(Lorg/jfzr/game/GameContext;" + SESSION + "Lorg/jfzr/protocol/Packet;)";
   static final String ID = "local-cogwheel";
   /** Giống CogFix.CHANNELS: login_channel + channel Cogwheel. */
   static final String CHANNELS = "(SELECT * FROM login_channel UNION ALL SELECT '" + ID + "' AS id,"
      + " (SELECT coalesce(max(number),0)+1 FROM login_channel) AS number, 'Cogwheel''s Gear Labyrinth' AS title, 1 AS enabled,"
      + " 1000 AS capacity, 0 AS min_pvp_point, 0 AS max_pvp_point, 'Type11' AS property_id, 500 AS crowded_low, 900 AS crowded_high"
      + " WHERE NOT EXISTS (SELECT 1 FROM login_channel WHERE id='" + ID + "'))";

   public static void main(String[] a) throws Exception {
      new JarHook(FIXN + ".class")
         .patch("org/jfzr/game/SessionSelectionSync.class", Patcher::patchSelection)
         .patch("org/jfzr/protocol/LoginBusinessFrames.class", Patcher::patchLogin)
         .patch("org/jfzr/handler/GatewayHandler.class", Patcher::patchGateway)
         .main(a);
   }

   /** SessionSelectionSync.onPacket(ctx, s, p): đầu hàm -> CogFix.onSelection(ctx, s, p). */
   static byte[] patchSelection(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("onPacket") || !m.desc.equals(SELD + "Z") || (m.access & Opcodes.ACC_STATIC) == 0) {
            continue;
         }
         InsnList l = new InsnList();
         l.add(new VarInsnNode(Opcodes.ALOAD, 0));
         l.add(new VarInsnNode(Opcodes.ALOAD, 1));
         l.add(new VarInsnNode(Opcodes.ALOAD, 2));
         l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "onSelection", SELD + "V", false));
         m.instructions.insert(l);
         m.maxStack = Math.max(m.maxStack, 3);
         hits++;
      }
      if (hits != 1) {
         throw new IllegalStateException("SessionSelectionSync.onPacket not found");
      }
      return write(cn);
   }

   /**
    * LoginBusinessFrames:
    * - channelList(): SQL đọc login_channel -> ghép thêm channel Cogwheel.
    * - allowSwitchChannel(s) / switchChannelResult(s): setting("default.channel.id") -> CogFix.channelFor(..., s).
    * - switchChannelResult(s): đầu hàm CogFix.onResult(ctx, s); SQL tra channel cũng ghép channel Cogwheel.
    */
   static byte[] patchLogin(byte[] b) {
      ClassNode cn = node(b);
      int list = 0, allow = 0, result = 0, restore = 0;
      for (MethodNode m : cn.methods) {
         boolean isList = m.name.equals("channelList") && m.desc.equals("()Lorg/jfzr/protocol/Packet;");
         boolean isAllow = m.name.equals("allowSwitchChannel") && m.desc.equals("(" + SESSION + ")Lorg/jfzr/protocol/Packet;");
         boolean isResult = m.name.equals("switchChannelResult") && m.desc.equals("(" + SESSION + ")Lorg/jfzr/protocol/Packet;");
         if (!isList && !isAllow && !isResult) {
            continue;
         }
         for (AbstractInsnNode n = m.instructions.getFirst(); n != null; n = n.getNext()) {
            if (!(n instanceof LdcInsnNode ldc) || !(ldc.cst instanceof String str)) {
               continue;
            }
            if (isList && str.equals("SELECT * FROM login_channel ORDER BY number")) {
               ldc.cst = "SELECT * FROM " + CHANNELS + " ORDER BY number";
               list++;
            } else if (isResult && str.equals("SELECT id,number,title FROM login_channel WHERE id=? AND enabled=1")) {
               ldc.cst = "SELECT id,number,title FROM " + CHANNELS + " WHERE id=? AND enabled=1";
               result++;
            } else if ((isAllow || isResult) && str.equals("default.channel.id")
               && n.getNext() instanceof MethodInsnNode call && call.name.equals("setting")) {
               InsnList l = new InsnList();
               l.add(new VarInsnNode(Opcodes.ALOAD, 1));
               l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "channelFor", "(Ljava/lang/String;" + SESSION + ")Ljava/lang/String;", false));
               m.instructions.insert(call, l);
               m.maxStack += 1;
               if (isAllow) {
                  allow++;
               } else {
                  result += 10;
               }
            }
         }
         if (isResult) {
            InsnList l = new InsnList();
            l.add(new VarInsnNode(Opcodes.ALOAD, 0));
            l.add(new FieldInsnNode(Opcodes.GETFIELD, "org/jfzr/protocol/LoginBusinessFrames", "ctx", "Lorg/jfzr/game/GameContext;"));
            l.add(new VarInsnNode(Opcodes.ALOAD, 1));
            l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "onResult", "(Lorg/jfzr/game/GameContext;" + SESSION + ")V", false));
            m.instructions.insert(l);
            m.maxStack = Math.max(m.maxStack, 2);
            restore++;
         }
      }
      if (list != 1 || allow != 1 || result != 11 || restore != 1) {
         throw new IllegalStateException("LoginBusinessFrames patch points: list=" + list + " allow=" + allow + " result=" + result + " restore=" + restore);
      }
      return write(cn);
   }

   /** GatewayHandler.onRequestSwitchChannel(s, p): đầu hàm -> CogFix.onGateway(s, p) (client đổi channel qua gateway). */
   static byte[] patchGateway(byte[] b) {
      ClassNode cn = node(b);
      int hits = 0;
      for (MethodNode m : cn.methods) {
         if (!m.name.equals("onRequestSwitchChannel") || !m.desc.equals("(" + SESSION + "Lorg/jfzr/protocol/Packet;)V")) {
            continue;
         }
         InsnList l = new InsnList();
         l.add(new VarInsnNode(Opcodes.ALOAD, 1));
         l.add(new VarInsnNode(Opcodes.ALOAD, 2));
         l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FIXN, "onGateway", "(" + SESSION + "Lorg/jfzr/protocol/Packet;)V", false));
         m.instructions.insert(l);
         m.maxStack = Math.max(m.maxStack, 2);
         hits++;
      }
      if (hits != 1) {
         throw new IllegalStateException("GatewayHandler.onRequestSwitchChannel not found");
      }
      return write(cn);
   }
}
