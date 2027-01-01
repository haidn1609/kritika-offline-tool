package org.jfzr.modfix;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jfzr.feature.FeatureDb;
import io.netty.util.Attribute;
import io.netty.util.AttributeKey;
import org.jfzr.game.GameContext;
import org.jfzr.protocol.ItemHash;
import org.jfzr.protocol.Packet;
import org.jfzr.protocol.PetFixWire;
import org.jfzr.session.Session;

/**
 * Mod "Fix pet": server gửi item pet với EventOptions rỗng nên client không có skill pet
 * (nút bật/tắt nhặt đồ, skill triệu hồi, skill bị động). Bổ sung EventOptions theo
 * ItemInfo.EquipInfo_EventOptionList, giống cách MainStat gắn event cho item.
 * Được gọi ở cuối PetPlus.decorate(Map, Connection, InvRow).
 */
public final class PetFix {
   private static final Map<String, Def> CACHE = new ConcurrentHashMap<>();

   /** Dữ liệu ItemInfo của pet: danh sách EventOption và cặp Status đầu tiên (key, value). */
   private record Def(List<String> ids, String statusKey, Float statusValue) {
   }

   /** Những EventOption pet đã đăng ký với client: {playerSerial, characterId, Map<serial, event>}. */
   private static final AttributeKey<Object[]> PUBLISHED = AttributeKey.valueOf("modfix.petfix.events");
   private static final int CREATE_PLAYER_ACTOR = 7641;
   private static final int SET_EQUIPMENT = 19427;
   private static final int EQUIP_REFRESH = 8730;
   /** Thời điểm nhận CreatePlayerActor, chờ SetEquipment INVALIDATE rồi mới đăng ký EventOption pet. */
   private static final AttributeKey<Long> PENDING = AttributeKey.valueOf("modfix.petfix.pending");
   private static final long PENDING_TIMEOUT_MS = 3000L;

   private static String changeType(byte[] body) {
      try {
         return org.jfzr.protocol.EquipmentCodec.equipmentChangeType(body);
      } catch (Throwable t) {
         return "";
      }
   }

   private PetFix() {
   }

   /**
    * Client chỉ đưa EventOption vào EventOptionController khi nhận EventOptionChangePacket
    * (giống Ability). Không có bước này thì skill pet (phím 6/7) và tự nhặt đồ không bao giờ chạy.
    * Gọi ở đầu AbilitySystem.afterPacket: sau SetEquipment thì đồng bộ EventOption của pet đang mặc.
    */
   /**
    * Client hỏi server xác nhận trước khi chạy skill pet (RequestVerifyEventOption); server gốc bỏ qua
    * nên bấm 6/7 không ra gì. Trả VerifyEventOptionResult hợp lệ. Gọi ở đầu AbilitySystem.route.
    */
   public static boolean route(GameContext ctx, Session s, Packet p) {
      try {
         if (ctx == null || s == null || p == null || p.opcode() != PetFixWire.REQUEST_VERIFY) {
            return false;
         }
         List<Long> serials = PetFixWire.verifySerials(p.body());
         ctx.sendRaw(s, PetFixWire.verifyResult(serials));
         System.out.println("[petfix] VerifyEventOption " + serials);
         return true;
      } catch (Throwable t) {
         System.err.println("[petfix] route " + t);
         return false;
      }
   }

   @SuppressWarnings("unchecked")
   public static void afterPacket(GameContext ctx, Session s, Packet p) {
      try {
         if (ctx == null || s == null || p == null) {
            return;
         }
         int op = p.opcode();
         Attribute<Long> pending = s.channel().attr(PENDING);
         if (op == CREATE_PLAYER_ACTOR) {
            // Đang nạp stage mới: client đã xoá hết EventOption (cờ "đang trong stage" = 0). Chưa gửi ngay:
            // ngay sau CreatePlayer server còn gửi SetEquipment INVALIDATE; handler của gói đó (0x1f19ec0)
            // thấy pet vừa được tạo + skill pet INPUT đã đăng ký thì tự khởi động cooldown như khi đổi pet.
            // Vì vậy chờ gói INVALIDATE đi xong mới đăng ký (vẫn trước StageStart nên không bị precooldown).
            s.channel().attr(PUBLISHED).set(null);
            pending.set(System.currentTimeMillis());
            return;
         }
         Long since = pending.get();
         if (since != null) {
            boolean invalidate = op == SET_EQUIPMENT && "INVALIDATE".equals(changeType(p.body()));
            // Dự phòng: không thấy INVALIDATE thì vẫn đăng ký sau một lúc để không mất skill pet.
            if (!invalidate && System.currentTimeMillis() - since < PENDING_TIMEOUT_MS) {
               return;
            }
            pending.set(null);
         } else if (op != SET_EQUIPMENT && op != EQUIP_REFRESH) {
            return;
         }
         int serial = s.playerSerial();
         int cid = s.characterId();
         if (serial == 0 || cid <= 0) {
            return;
         }

         Map<Long, Object> now = new LinkedHashMap<>();
         try (Connection c = ctx.database().open();
              PreparedStatement ps = c.prepareStatement(
                 "select id, item_id from character_inventory where character_id=? and tab=6 and equipped=1 order by id")) {
            ps.setLong(1, cid);
            try (ResultSet rs = ps.executeQuery()) {
               while (rs.next()) {
                  FeatureDb.InvRow row = new FeatureDb.InvRow(rs.getLong(1), 0, 6, 0L, rs.getString(2), 1, true, "");
                  Map<String, Object> it = events(new LinkedHashMap<>(), c, row);
                  if (it.get("EventOptions") instanceof List<?> l) {
                     for (Object o : l) {
                        if (o instanceof Map<?, ?> m && m.get("Value") instanceof Map<?, ?> v && v.get("Serial") instanceof Number n) {
                           now.put(n.longValue(), o);
                        }
                     }
                  }
               }
            }
         }

         Attribute<Object[]> a = s.channel().attr(PUBLISHED);
         Object[] prev = a.get();
         Map<Long, Object> old = prev != null && ((Integer) prev[0]) == serial && ((Integer) prev[1]) == cid
            ? (Map<Long, Object>) prev[2] : Map.of();
         List<Long> removed = new ArrayList<>();
         for (Long k : old.keySet()) {
            if (!now.containsKey(k)) {
               removed.add(k);
            }
         }
         List<Object> added = new ArrayList<>();
         for (Map.Entry<Long, Object> e : now.entrySet()) {
            if (!old.containsKey(e.getKey())) {
               added.add(e.getValue());
            }
         }
         if (!removed.isEmpty() || !added.isEmpty()) {
            ctx.sendRaw(s, PetFixWire.events(Integer.toUnsignedLong(serial), removed, added));
            System.out.println("[petfix] EventOptionChange actor=" + serial + " +" + added.size() + " -" + removed.size());
         }
         a.set(new Object[] {serial, cid, now});
      } catch (Throwable t) {
         System.err.println("[petfix] afterPacket " + t);
      }
   }

   @SuppressWarnings("unchecked")
   public static Map<String, Object> events(Map<String, Object> item, Connection c, FeatureDb.InvRow row) {
      try {
         if (item == null || row == null || row.tab() != 6 || row.itemId() == null) {
            return item;
         }

         Def def = CACHE.computeIfAbsent(row.itemId(), k -> load(c, k));
         if (def == null) {
            return item;
         }
         List<String> ids = def.ids();
         Map<String, Object> out = status(item, def);
         if (ids.isEmpty()) {
            return out;
         }

         Object cur = item.get("EventOptions");
         List<Object> list = new ArrayList<>(cur instanceof List<?> l ? (List<Object>) l : List.of());
         Set<Long> have = new HashSet<>();
         for (Object o : list) {
            if (o instanceof Map<?, ?> m && m.get("Value") instanceof Map<?, ?> v && v.get("Hash") instanceof Number n) {
               have.add(n.longValue());
            }
         }

         boolean added = false;
         for (String id : ids) {
            long h = Integer.toUnsignedLong(ItemHash.of(id));
            if (!have.add(h)) {
               continue;
            }
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("Hash", h);
            v.put("SkillId", "");
            v.put("SkillLevel", 0L);
            v.put("Params", List.of());
            v.put("ParentType", "PET_ITEM"); // client lọc EventOption của pet theo ParentType=5 (PET_ITEM)
            v.put("Serial", serial(id, row.id(), list));
            v.put("UseInPvp", 0L);
            v.put("AbilityEffect", "");
            v.put("AbilityIncreaseValue", 0.0F);
            list.add(Map.of("Value", v));
            added = true;
         }

         if (!added) {
            return out;
         }
         out = new LinkedHashMap<>(out);
         out.put("EventOptions", list);
         return out;
      } catch (Throwable t) {
         System.err.println("[petfix] " + t);
         return item;
      }
   }

   /**
    * Client (hàm dựng tooltip skill pet, mục 1 = skill bị động) chỉ nhận skill bị động khi Status của
    * item có MonsterKillExpBonusRate hoặc StageClearExpBonusRate. Server gốc chỉ chép Status từ ItemInfo
    * cho trang bị thường (type Apple::ItemInfo), bỏ sót pet (Apple::Sdb::ItemInfo) nên Status của pet rỗng:
    * mất mục bị động, danh sách skill bị dồn và nút tự nhặt đồ rơi vào ô 1 -> mất cờ bật/tắt ON/OFF.
    * Bổ sung đúng cặp EXP bonus từ ItemInfo (giống cách trang bị thường nhận Status).
    */
   @SuppressWarnings("unchecked")
   private static Map<String, Object> status(Map<String, Object> item, Def def) {
      String key = def.statusKey();
      if (key == null || def.statusValue() == null
         || !("MonsterKillExpBonusRate".equals(key) || "StageClearExpBonusRate".equals(key))) {
         return item;
      }
      Object cur = item.get("Status");
      List<Object> list = new ArrayList<>(cur instanceof List<?> l ? (List<Object>) l : List.of());
      for (Object o : list) {
         if (o instanceof Map<?, ?> m && key.equals(m.get("Key"))) {
            return item;
         }
      }
      Map<String, Object> kv = new LinkedHashMap<>();
      kv.put("Key", key);
      kv.put("Value", def.statusValue());
      list.add(kv);
      Map<String, Object> out = new LinkedHashMap<>(item);
      out.put("Status", list);
      return out;
   }

   /**
    * Serial phải duy nhất trên toàn nhân vật: client phân biệt EventOption theo serial.
    * Skill nhân vật dùng serial tự tăng (1, 2, 3...) nên không thể dùng 1..n theo item.
    * Dùng hash(id skill + id item) giống cách Soul dùng hash làm serial.
    */
   static long serial(String eventId, long inventoryId, List<Object> existing) {
      Set<Long> used = new HashSet<>();
      for (Object o : existing) {
         if (o instanceof Map<?, ?> m && m.get("Value") instanceof Map<?, ?> v && v.get("Serial") instanceof Number n) {
            used.add(n.longValue());
         }
      }
      long s = Integer.toUnsignedLong(ItemHash.of(eventId + "#pet#" + inventoryId));
      while (s < 0x10000L || used.contains(s)) {
         s = (s * 31L + 7L) & 0xFFFFFFFFL;
      }
      return s;
   }

   /**
    * Client tạo actor pet với serial lấy từ map PetSerials (key = slot pet trong tab 3: 0 và 3).
    * Server gốc gửi rỗng -> cả 2 pet cùng serial mặc định 0 -> pet thứ 2 bị "Pet db insert fail".
    * Cấp serial riêng cho từng slot, cùng kiểu VehicleSerial (0x10000000 | actor).
    */
   public static void serials(Map<String, Object> player, org.jfzr.protocol.RoleBusinessFrames.Scene scene) {
      try {
         long a = Integer.toUnsignedLong(scene.actorSerial()) & 0x0FFFFFFFL;
         List<Object> l = new ArrayList<>();
         l.add(kv(0L, 0x20000000L | a));
         l.add(kv(3L, 0x30000000L | a));
         player.put("PetSerials", l);
      } catch (Throwable t) {
         // giữ nguyên nếu có lỗi
      }
   }

   private static Map<String, Object> kv(long k, long v) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("Key", k);
      m.put("Value", v);
      return m;
   }

   private static Def load(Connection c, String itemId) {
      List<String> res = new ArrayList<>();
      String key = null;
      Float value = null;
      try (PreparedStatement ps = c.prepareStatement(
            "select EquipInfo_EventOptionList, EquipInfo_Status_key, EquipInfo_Status_value from ItemInfo"
               + " where Id=? and InventoryTab='PET_TAB' order by row_id limit 1")) {
         ps.setString(1, itemId);
         try (ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
               if (rs.getString(1) != null) {
                  for (String s : rs.getString(1).split("\\|")) {
                     if (!s.isBlank()) {
                        res.add(s.trim());
                     }
                  }
               }
               key = rs.getString(2);
               try {
                  value = rs.getString(3) == null ? null : Float.valueOf(rs.getString(3).trim());
               } catch (NumberFormatException e) {
                  value = null;
               }
            }
         }
      } catch (Exception e) {
         System.err.println("[petfix] load " + itemId + ": " + e);
         return null;   // lỗi tạm thời: không lưu cache, lần sau đọc lại
      }
      return new Def(List.copyOf(res), key, value);
   }
}
