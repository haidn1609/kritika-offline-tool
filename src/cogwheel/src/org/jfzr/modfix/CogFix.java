package org.jfzr.modfix;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jfzr.data.dao.CharacterDao;
import org.jfzr.data.dao.CharacterProgressDao;
import org.jfzr.game.GameContext;
import org.jfzr.protocol.Packet;
import org.jfzr.session.Session;

/**
 * Mod "Cogwheel's Gear Labyrinth": thêm channel kiểu Type11 (ChannelPropertyInfo: SwitchingVillageId=RgSp_Camp01)
 * và làm được việc đổi channel khi đang trong game (server gốc luôn trả channel mặc định nên client bị treo).
 */
public final class CogFix {
   public static final String CHANNEL_ID = "local-cogwheel";

   /** Bảng login_channel + channel Cogwheel (không ghi vào DB, chỉ ghép khi đọc). */
   public static final String CHANNELS = "(SELECT * FROM login_channel UNION ALL SELECT '" + CHANNEL_ID + "' AS id,"
      + " (SELECT coalesce(max(number),0)+1 FROM login_channel) AS number, 'Cogwheel''s Gear Labyrinth' AS title, 1 AS enabled,"
      + " 1000 AS capacity, 0 AS min_pvp_point, 0 AS max_pvp_point, 'Type11' AS property_id, 500 AS crowded_low, 900 AS crowded_high"
      + " WHERE NOT EXISTS (SELECT 1 FROM login_channel WHERE id='" + CHANNEL_ID + "'))";

   /** Channel người chơi đã chọn (theo tài khoản). */
   private static final Map<String, String> CHANNEL = new ConcurrentHashMap<>();
   /** Nhân vật đang chơi lúc đổi channel (theo tài khoản) để kết nối mới biết nhân vật nào. */
   private static final Map<String, Integer> PLAYER = new ConcurrentHashMap<>();
   /** Làng trước khi vào khu Cogwheel (theo nhân vật) để đổi channel về thì trả lại. */
   private static final Map<Integer, String> PREV_VILLAGE = new ConcurrentHashMap<>();

   private CogFix() {
   }

   /** Đầu SessionSelectionSync.onPacket: ghi nhận yêu cầu đổi channel trong game (4761). Luôn để code gốc xử lý tiếp. */
   public static void onSelection(GameContext ctx, Session s, Packet p) {
      try {
         if (ctx == null || s == null || p == null || p.opcode() != 4761 || !s.identityFrameSent()) {
            return;
         }
         String target = wstr(p.body(), 0);
         int cid = s.characterId();
         System.out.println("[cogwheel] RequestSwitchChannel in-game channel='" + target + "' account=" + s.account() + " char=" + cid
            + " body=" + hex(p.body()));
         if (s.account() == null || s.account().isBlank()) {
            return;
         }
         String kind = wstr(p.body(), 1);   // BONUS_CHANNEL (cổng về) / SPECIAL_CHANNEL (nút The Neverway)
         if ((target == null || target.isBlank()) && "SPECIAL_CHANNEL".equals(kind)) {
            target = CHANNEL_ID;
         }
         if (target == null || target.isBlank()) {
            // channel rỗng (cổng "Portal to ..." trong khu Cogwheel) = về channel thường (mặc định)
            CHANNEL.remove(s.account());
         } else {
            String[] sw = switching(ctx, target);
            CharacterDao.Character ch = cid > 0 ? ctx.characters().findById(cid) : null;
            int need = sw == null ? 0 : parseInt(sw[1]);
            if (sw != null && (ch == null || ch.level() < need)) {
               // chưa đủ cấp: giữ channel thường, client kết nối lại và về làng như cũ
               System.out.println("[cogwheel] denied: level " + (ch == null ? "?" : ch.level()) + " < " + need);
               CHANNEL.remove(s.account());
            } else {
               CHANNEL.put(s.account(), target);
            }
         }
         if (cid > 0) {
            PLAYER.put(s.account(), cid);
         }
      } catch (Throwable t) {
         System.err.println("[cogwheel] onSelection " + t);
      }
   }

   /** Đầu GatewayHandler.onRequestSwitchChannel: client gửi yêu cầu đổi channel qua kết nối gateway. */
   public static void onGateway(Session s, Packet p) {
      try {
         if (s == null || p == null || s.account() == null || s.account().isBlank()) {
            return;
         }
         String target = wstr(p.body(), 0);
         System.out.println("[cogwheel] RequestSwitchChannel gateway channel='" + target + "' account=" + s.account());
         if (target != null && !target.isBlank()) {
            CHANNEL.put(s.account(), target);
         }
      } catch (Throwable t) {
         System.err.println("[cogwheel] onGateway " + t);
      }
   }

   /** Đầu switchChannelResult (kết nối game mới): đặt làng cho mọi nhân vật của tài khoản theo channel đã chọn. */
   public static void onResult(GameContext ctx, Session s) {
      restore(ctx, s);
      try {
         if (ctx == null || s == null || s.account() == null || s.account().isBlank()) {
            return;
         }
         String channel = CHANNEL.get(s.account());
         String[] sw = channel == null ? null : switching(ctx, channel);
         int enter = sw == null ? 0 : parseInt(sw[1]);
         System.out.println("[cogwheel] SwitchChannel account=" + s.account() + " channel=" + channel + " village=" + (sw == null ? null : sw[0]));
         for (CharacterDao.Character ch : ctx.characters().listByLogin(s.account())) {
            village(ctx, (int) ch.id(), sw != null && ch.level() >= enter ? sw[0] : null);
         }
      } catch (Throwable t) {
         System.err.println("[cogwheel] onResult " + t);
      }
   }

   /** Thay cho setting("default.channel.id") trong allowSwitchChannel / switchChannelResult. */
   public static String channelFor(String def, Session s) {
      try {
         String c = s == null || s.account() == null ? null : CHANNEL.get(s.account());
         return c == null || c.isBlank() ? def : c;
      } catch (Throwable t) {
         return def;
      }
   }

   /** Đầu switchChannelResult: kết nối mới sau khi đổi channel trong game -> gắn lại nhân vật đang chơi. */
   private static void restore(GameContext ctx, Session s) {
      try {
         if (s == null || s.account() == null || s.characterId() > 0) {
            return;
         }
         Integer cid = PLAYER.remove(s.account());
         if (cid != null) {
            s.characterId(cid);
            // Gắn lại cả accountId như SelectPlayer; thiếu nó Roster.owner báo "character not selected"
            // (dùng scroll imprint, chế tạo imprint, thưởng Knights... đều hỏng sau khi đổi kênh).
            CharacterDao.Character ch = ctx.characters().findById(cid);
            if (ch != null) {
               s.accountId(ch.accountId());
            }
            System.out.println("[cogwheel] SwitchChannel reconnect account=" + s.account() + " char=" + cid + " channel=" + CHANNEL.get(s.account()));
         }
      } catch (Throwable t) {
         System.err.println("[cogwheel] restore " + t);
      }
   }

   /** Cập nhật làng hiện tại: vào channel có SwitchingVillageId -> làng đó; về channel thường -> làng cũ. */
   private static void village(GameContext ctx, int cid, String switching) {
      CharacterProgressDao.Progress pr = ctx.progress().find(cid);
      if (pr == null || !pr.tutorialDone()) {
         return;
      }
      String cur = pr.currentVillage();
      if (switching != null && !switching.isBlank()) {
         if (switching.equals(cur)) {
            return;
         }
         if (cur != null && !cur.isBlank() && !isSwitchingVillage(ctx, cur)) {
            savePrev(ctx, cid, cur);
         }
         ctx.progress().recordVillageEnter(cid, switching);
         System.out.println("[cogwheel] char=" + cid + " village " + cur + " -> " + switching);
      } else if (cur != null && isSwitchingVillage(ctx, cur)) {
         String back = loadPrev(ctx, cid);
         if (back == null || back.isBlank()) {
            back = ctx.stageInfos().setting("default_village");
         }
         if (back != null && !back.isBlank()) {
            ctx.progress().recordVillageEnter(cid, back);
            System.out.println("[cogwheel] char=" + cid + " village " + cur + " -> " + back);
         }
      }
   }

   private static final String PREV_TABLE = "CREATE TABLE IF NOT EXISTS modfix_cogwheel_prev(character_id INTEGER PRIMARY KEY, village TEXT)";

   private static void savePrev(GameContext ctx, int cid, String village) {
      PREV_VILLAGE.put(cid, village);
      try (Connection c = ctx.database().open()) {
         c.createStatement().execute(PREV_TABLE);
         try (PreparedStatement ps = c.prepareStatement("INSERT OR REPLACE INTO modfix_cogwheel_prev(character_id, village) VALUES(?,?)")) {
            ps.setInt(1, cid);
            ps.setString(2, village);
            ps.executeUpdate();
         }
      } catch (Exception e) {
         System.err.println("[cogwheel] savePrev " + e);
      }
   }

   private static String loadPrev(GameContext ctx, int cid) {
      String v = PREV_VILLAGE.get(cid);
      if (v != null) {
         return v;
      }
      try (Connection c = ctx.database().open()) {
         c.createStatement().execute(PREV_TABLE);
         try (PreparedStatement ps = c.prepareStatement("SELECT village FROM modfix_cogwheel_prev WHERE character_id=?")) {
            ps.setInt(1, cid);
            try (ResultSet rs = ps.executeQuery()) {
               return rs.next() ? rs.getString(1) : null;
            }
         }
      } catch (Exception e) {
         return null;
      }
   }

   /** {SwitchingVillageId, EnterLevel} của channel, null nếu channel thường. */
   private static String[] switching(GameContext ctx, String channelId) {
      try (Connection c = ctx.database().open();
           PreparedStatement ps = c.prepareStatement("SELECT p.SwitchingVillageId, p.EnterLevel FROM " + CHANNELS
              + " ch JOIN ChannelProperty p ON p.Id=ch.property_id WHERE ch.id=? ORDER BY p.row_id LIMIT 1")) {
         ps.setString(1, channelId);
         try (ResultSet rs = ps.executeQuery()) {
            if (rs.next() && rs.getString(1) != null && !rs.getString(1).isBlank()) {
               return new String[]{rs.getString(1), rs.getString(2) == null ? "0" : rs.getString(2)};
            }
            return null;
         }
      } catch (Exception e) {
         System.err.println("[cogwheel] switching " + e);
         return null;
      }
   }

   private static int parseInt(String v) {
      try {
         return Integer.parseInt(v.trim());
      } catch (Exception e) {
         return 0;
      }
   }

   /** Chuỗi UTF-16LE thứ idx trong body (mỗi chuỗi: u16 số ký tự gồm cả \0, rồi dữ liệu). */
   private static String wstr(byte[] b, int idx) {
      int o = 0;
      for (int i = 0; b != null && o + 2 <= b.length; i++) {
         int n = (b[o] & 0xff) | (b[o + 1] & 0xff) << 8;
         o += 2;
         if (o + n * 2 > b.length) {
            return null;
         }
         if (i == idx) {
            String v = new String(b, o, n * 2, java.nio.charset.StandardCharsets.UTF_16LE);
            int z = v.indexOf('\0');
            return z >= 0 ? v.substring(0, z) : v;
         }
         o += n * 2;
      }
      return null;
   }

   private static String hex(byte[] b) {
      StringBuilder sb = new StringBuilder();
      for (int i = 0; b != null && i < b.length && i < 64; i++) {
         sb.append(String.format("%02x", b[i]));
      }
      return sb.toString();
   }

   private static boolean isSwitchingVillage(GameContext ctx, String village) {
      try (Connection c = ctx.database().open();
           PreparedStatement ps = c.prepareStatement("SELECT 1 FROM ChannelProperty WHERE SwitchingVillageId=? LIMIT 1")) {
         ps.setString(1, village);
         try (ResultSet rs = ps.executeQuery()) {
            return rs.next();
         }
      } catch (Exception e) {
         return false;
      }
   }
}
