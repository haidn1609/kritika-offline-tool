package org.jfzr.modfix;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import org.jfzr.data.dao.InventoryCapacityDao;
import org.jfzr.game.GameContext;
import org.jfzr.game.ReadScope;
import org.jfzr.protocol.InventoryBuilder;
import org.jfzr.protocol.Packet;
import org.jfzr.session.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Mod "fix expand inventory".
 *
 * Client native chỉ đặt kích thước túi đồ từ bảng Inventories (opcode 63012) gửi lúc chọn nhân vật.
 * Server gốc sau khi mở rộng (mua cash / lên cấp) chỉ gửi 9317 INVENTORY_EXPAND_LEVEL, nên:
 *  - UI mở khoá hàng mới nhưng native vẫn giữ số ô cũ -> báo full / đồ vào ô mới không hiển thị.
 *  - Khi đổi nhân vật, bảng rỗng gửi đi chỉ dài bằng capacity của nhân vật mới, các ô phía sau
 *    vẫn giữ đồ của nhân vật trước.
 */
public final class InvFix {
   private static final Logger log = LoggerFactory.getLogger(InvFix.class);
   private static final int TABLE_OPCODE = 63012;
   /** session -> {characterId, số ô ROLE đã gửi cho client} */
   private static final Map<Session, long[]> SENT = Collections.synchronizedMap(new WeakHashMap<>());
   private static volatile int maxSlots = -1;

   private InvFix() {
   }

   /** Thay cho ctx.sendPacket(session, bảng 63012) trong vòng lặp SelectPlayer. */
   /** Tab Costume (AVATAR_TAB = 4): client luôn mở sẵn 5 trang x 64 ô, server gốc cố định 32 -> báo đầy sai. */
   public static final int AVATAR_CAPACITY = 5 * 64;

   public static boolean avatarTab(int tab) {
      return tab == 4;
   }

   /** Sức chứa tab Costume (không phụ thuộc cấp độ hay số lần mở rộng). */
   public static int slots(Connection c, long characterId) {
      return AVATAR_CAPACITY;
   }

   public static void selectTable(GameContext ctx, Session s, Packet p) {
      try {
         if (p.opcode() == TABLE_OPCODE && s.characterId() > 0) {
            byte[] b = p.body();
            int tab = u16(b, 0) | u16(b, 2) << 16;
            if (isRole(ctx, tab)) {
               int pos = 4;
               String account = wstr(b, pos);
               pos += 2 + u16(b, pos) * 2;
               String name = wstr(b, pos);
               pos += 2 + u16(b, pos) * 2;
               int cap = u16(b, pos + 4);
               int max = maxSlots(ctx);
               if (cap < max) {
                  // Xoá sạch mọi ô (kể cả ô mở rộng) trước khi đặt lại đúng capacity của nhân vật này
                  ctx.sendPacket(s, new Packet(TABLE_OPCODE, InventoryBuilder.build(account, name, tab, List.of(), max)));
               }
               SENT.put(s, new long[]{s.characterId(), cap});
            }
         }
      } catch (RuntimeException e) {
         log.warn("[invfix] select table: {}", e.toString());
      }

      ctx.sendPacket(s, p);
   }

   /** Gọi ở cuối InventoryCapacitySync.publish: capacity đổi thì gửi lại bảng túi đồ. */
   public static void after(GameContext ctx, Session s) {
      try {
         int cid = s.characterId();
         if (cid <= 0) {
            return;
         }

         int slots = new InventoryCapacityDao(ctx.database()).state(cid).slots();
         long[] prev = SENT.put(s, new long[]{cid, slots});
         if (prev != null && prev[0] == cid && prev[1] != slots) {
            log.info("[invfix] char={} capacity {} -> {}, resend inventory tables", new Object[]{cid, prev[1], slots});
            ctx.features().pushInventory(s);
         }
      } catch (RuntimeException e) {
         log.warn("[invfix] capacity sync: {}", e.toString());
      }
   }

   private static boolean isRole(GameContext ctx, int tab) {
      try (Connection c = ReadScope.open(ctx.database());
           PreparedStatement ps = c.prepareStatement("SELECT scope FROM inventory_tab_map WHERE tab_value=? AND code<>'PENDING'")) {
         ps.setInt(1, tab);
         try (ResultSet rs = ps.executeQuery()) {
            return rs.next() && "ROLE".equals(rs.getString(1));
         }
      } catch (Exception e) {
         return false;
      }
   }

   private static int maxSlots(GameContext ctx) {
      int m = maxSlots;
      if (m > 0) {
         return m;
      }

      m = 64;
      try (Connection c = ReadScope.open(ctx.database());
           Statement st = c.createStatement();
           ResultSet rs = st.executeQuery("SELECT MAX(CAST(SlotSize AS INTEGER)) FROM InventoryExtendLevelInfo WHERE src_file='GeneralInfo_CN.xml'")) {
         if (rs.next() && rs.getInt(1) > 0) {
            m = rs.getInt(1);
         }
      } catch (Exception e) {
         log.warn("[invfix] max slots: {}", e.toString());
      }

      maxSlots = m;
      return m;
   }

   private static int u16(byte[] b, int i) {
      return b[i] & 255 | (b[i + 1] & 255) << 8;
   }

   private static String wstr(byte[] b, int pos) {
      int n = u16(b, pos);
      return new String(b, pos + 2, n * 2, StandardCharsets.UTF_16LE).replace("\u0000", "");
   }
}
