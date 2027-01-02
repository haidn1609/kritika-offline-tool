package org.jfzr.data.dao;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jfzr.game.GameContext;
import org.jfzr.protocol.OpcodeHash;
import org.jfzr.protocol.Packet;
import org.jfzr.protocol.PacketReader;
import org.jfzr.protocol.PacketWriter;
import org.jfzr.protocol.PackageUseCodec;
import org.jfzr.protocol.QuestCodec;
import org.jfzr.session.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Mod "Fix essence".
 * 1) Khảm essence: client gửi InventorySystem::RequestEnchant (40784) {u32 1, u16 ô essence, u32 0, u16 ô trang bị,
 *    u32 chỉ số slot essence}. Server gốc chỉ nhận essence qua UseForItem (45445, thiếu u32 cuối) trong Engraving,
 *    nên RequestEnchant rơi vào luồng enchant orb -> "The enchant orb does not match...". Mod chuyển sang Engraving.
 * 1b) Hiển thị: tooltip đọc Item::ExtendData.Essences (cờ 0x400000), server chỉ gửi danh sách EssenceData cơ bản
 *    -> cuối Engraving.render thêm ExtendInfo {Flags|0x400000, Essences=[id...]}.
 * 2) Mở nhiều hộp chọn essence: danh sách SelectItemIds có thể lặp tên hoặc có mục số lượng 0 -> server gốc báo
 *    "Invalid package item selection". Mod gộp mục trùng và bỏ mục 0.
 */
public final class EssFix {
   static final Logger log = LoggerFactory.getLogger("org.jfzr.modfix.EssFix");
   static final int REQUEST_ENCHANT = 40784;
   static final int USE_FOR_ITEM = 45445;
   static final int ENCHANT_REPLY = 18655;

   private EssFix() {
   }

   /** Gọi đầu NativeAction.gear; true = đã xử lý (essence), false = để luồng enchant orb gốc chạy tiếp. */
   public static boolean enchant(GameContext ctx, Session s, Packet p) {
      if (p.opcode() != REQUEST_ENCHANT) {
         return false;
      }
      byte[] b = p.body();
      if (b.length < 16) {
         return false;
      }
      long ch = s.characterId();
      int slot;
      try {
         PacketReader r = new PacketReader(b);
         if (r.u32() != 1L) {
            return false;
         }
         slot = r.u16();
      } catch (RuntimeException e) {
         return false;
      }
      long before;
      try (Connection c = ctx.database().open()) {
         if (Workshop.num(c,
               "select count(*) from character_inventory v join ItemInfo i on i.row_id=v.item_row_id where v.character_id=? and v.slot_index=? and v.tab=1 and i.UsableInfo_UseEffect='ESSENCE'",
               ch, slot) == 0L) {
            return false;
         }
         before = stack(c, ch, slot);
      } catch (Exception e) {
         log.warn("[essfix] kiểm tra essence lỗi: " + e);
         return false;
      }
      // bỏ u32 chỉ số slot essence (offset 12) -> định dạng UseForItem mà Engraving đọc
      byte[] u = new byte[b.length - 4];
      System.arraycopy(b, 0, u, 0, 12);
      System.arraycopy(b, 16, u, 12, b.length - 16);
      boolean ok = false;
      try {
         Engraving.handle(ctx, s, new Packet(USE_FOR_ITEM, u));
         try (Connection c = ctx.database().open()) {
            ok = stack(c, ch, slot) < before;
         }
      } catch (Exception e) {
         log.warn("[essfix] khảm essence lỗi: " + e);
      }
      ctx.sendPacket(s, new Packet(ENCHANT_REPLY, new PacketWriter().u32(ok ? 0L : 1L).toByteArray()));
      log.info("[essfix] char={} RequestEnchant essence slot={} -> {}", ch, slot, ok ? "OK" : "FAIL");
      return true;
   }

   /** Gọi trước mỗi ARETURN của Engraving.render(Map, Connection, long). */
   public static Map<String, Object> extend(Map<String, Object> m) {
      try {
         if (m == null || !(m.get("Essences") instanceof List<?> l) || l.isEmpty()) {
            return m;
         }
         List<Map<String, Object>> ids = new ArrayList<>();
         for (Object o : l) {
            if (o instanceof Map<?, ?> x && x.get("Value") instanceof Map<?, ?> v && v.get("Id") instanceof String id && !id.isBlank()) {
               ids.add(Map.of("Value", id));
            }
         }
         if (ids.isEmpty()) {
            return m;
         }
         LinkedHashMap<String, Object> ext = new LinkedHashMap<>();
         if (m.get("ExtendInfo") instanceof Map<?, ?> old) {
            old.forEach((k, v) -> ext.put(String.valueOf(k), v));
         }
         // client (Item::ExtendData) coi Version <= 4 là định dạng cũ và đọc mọi trường bất kể cờ -> lệch luồng, crash.
         // Mặc định của client là 5.
         if (!(ext.get("Version") instanceof Number v) || v.longValue() <= 4L) {
            ext.put("Version", 5L);
         }
         ext.put("Flags", ((Number) ext.getOrDefault("Flags", 0L)).longValue() | 0x400000L);
         ext.put("Essences", List.copyOf(ids));
         LinkedHashMap<String, Object> r = new LinkedHashMap<>(m);
         r.put("OptionalFlags", ((Number) r.getOrDefault("OptionalFlags", 0L)).longValue() | 1L);
         r.put("ExtendInfo", ext);
         return r;
      } catch (RuntimeException e) {
         log.warn("[essfix] extend lỗi: " + e);
         return m;
      }
   }

   static long stack(Connection c, long ch, int slot) throws Exception {
      return Workshop.num(c, "select coalesce(sum(stack_count),0) from character_inventory where character_id=? and tab=1 and slot_index=?", ch, slot);
   }

   /** Thay PackageUseCodec.request: như bản gốc nhưng gộp tên trùng và bỏ mục số lượng 0. */
   public static PackageUseCodec.Request request(byte[] b) {
      PacketReader r = new PacketReader(b);
      String item = QuestCodec.readString(r);
      String require = QuestCodec.readString(r);
      if (r.u16() != OpcodeHash.hash16("SelectItemIds") || r.u16() != OpcodeHash.hash16("associative_array")) {
         throw new IllegalArgumentException("Invalid package selection map");
      }
      long n = r.u32();
      if (n > 1024L || n * 6L > r.remaining()) {
         throw new IllegalArgumentException("Invalid package selection count");
      }
      LinkedHashMap<String, Integer> sel = new LinkedHashMap<>();
      for (int k = 0; k < n; k++) {
         String id = QuestCodec.readString(r);
         long cnt = r.u32();
         if (id.isBlank() || cnt < 0 || cnt > 1_000_000L) {
            throw new IllegalArgumentException("Invalid package item selection");
         }
         if (cnt > 0) {
            sel.merge(id, (int) cnt, Math::addExact);
         }
      }
      int count = (int) r.u32();
      int tab = (int) r.u32();
      int slot = r.u16();
      int cash = r.u8();
      if (item.isBlank() || count < 1 || cash > 1 || (r.remaining() != 0 && r.remaining() != 3)) {
         throw new IllegalArgumentException("Invalid package request tail");
      }
      return new PackageUseCodec.Request(item, require, Map.copyOf(sel), count, tab, slot, cash == 1);
   }
}
