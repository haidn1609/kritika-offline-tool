package org.jfzr.data.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;
import org.jfzr.game.GameContext;
import org.jfzr.game.StageLicenseSync;
import org.jfzr.protocol.Packet;
import org.jfzr.protocol.SdbSectorReader;
import org.jfzr.session.Session;

/**
 * Mod "Fix awk": nút "Approach the NPC" của popup "Awakening quest available!" gửi 9150 (RequestGuidePopup) với
 * quest id Awaken_Guide_New, nhưng server gốc (OvercomeGuide) chỉ xử lý Overcome_* -> không có gì xảy ra.
 * Dịch chuyển tới NPC nhận quest theo GuidePopupInfo.xml (AWAKEN: Ep06Village01 / Ep06Village_TwatYul).
 * Đặt trong package org.jfzr.data.dao để dùng lại OvercomeGuide.travel / Target / result và NativeAction.message.
 */
public final class AwkFix {
   /** GuidePopupInfo.xml (GuidePopupQuestType=AWAKEN): AcceptableQuestId -> FixedNpcId. */
   private static final Map<String, String> GUIDE = Map.of("Awaken_Guide_New", "Ep06Village_TwatYul");

   private AwkFix() {
   }

   /** Đầu OvercomeGuide.handle: true = đã xử lý. */
   public static boolean handle(GameContext ctx, Session s, Packet p) {
      if (ctx == null || s == null || p == null || p.opcode() != 9150) {
         return false;
      }
      String quest;
      try {
         quest = wstr(p.body());
      } catch (Throwable t) {
         return false;
      }
      String npc = quest == null ? null : GUIDE.get(quest);
      if (npc == null) {
         return false;
      }
      try {
         if (!s.villageEntry() || !s.identityFrameSent() || s.characterId() <= 0) {
            OvercomeGuide.result(ctx, s, 1);
            return true;
         }
         OvercomeGuide.Target t;
         String state;
         try (Connection c = ctx.database().open()) {
            state = questState(c, s.characterId(), quest);
            t = target(c, npc);
         }
         if (state == null) {
            OvercomeGuide.result(ctx, s, 1);
            NativeAction.message(ctx, s, "The Awakening quest is not available for this character yet (reach Lv50 first).");
            System.out.println("[awkfix] char=" + s.characterId() + " quest=" + quest + " not available");
            return true;
         }
         if (t == null) {
            throw new IllegalStateException("cannot find NPC " + npc);
         }
         StageLicenseSync.publish(ctx, s);
         if (!s.stageLicenseWires().containsKey(t.town())) {
            OvercomeGuide.result(ctx, s, 1);
            NativeAction.message(ctx, s, "Please unlock " + t.town() + " first by completing the previous main quests.");
            System.out.println("[awkfix] char=" + s.characterId() + " town " + t.town() + " not licensed");
            return true;
         }
         float[] pos = s.scenePosition();
         boolean near = t.town().equals(s.currentStage()) && t.sector().equals(s.combatSector())
            && pos != null && pos.length >= 3 && Math.hypot(pos[0] - t.x(), pos[2] - t.z()) < 3.0;
         if (near) {
            OvercomeGuide.result(ctx, s, 0);
            return true;
         }
         OvercomeGuide.travel(ctx, s, t);
         System.out.println("[awkfix] char=" + s.characterId() + " quest=" + quest + " state=" + state + " travel to " + t.town() + "/" + npc);
      } catch (Throwable e) {
         System.err.println("[awkfix] " + e);
         try {
            OvercomeGuide.result(ctx, s, 1);
         } catch (Throwable ignored) {
         }
      }
      return true;
   }

   /**
    * Cuối Growth.notifyReward (sau khi server gửi IS_AWAKEN/AP): bảng skill của client chỉ đọc trạng thái thức tỉnh
    * khi actor người chơi được tạo lại, nên nạp lại làng hiện tại ngay tại chỗ đang đứng để skill thức tỉnh mở luôn.
    */
   public static void afterReward(GameContext ctx, Session s, String quest) {
      try {
         if (ctx == null || s == null || AWAKENED.remove(s) == null || !s.villageEntry() || s.characterId() <= 0) {
            return;
         }
         String town = s.currentStage();
         String sector = s.combatSector();
         float[] pos = s.scenePosition();
         if (town == null || sector == null || pos == null || pos.length < 3) {
            return;
         }
         OvercomeGuide.Target t = new OvercomeGuide.Target(town, town, "", GUIDE.getOrDefault(quest, ""), sector, pos[0], pos[2]);
         OvercomeGuide.travel(ctx, s, t);
         System.out.println("[awkfix] char=" + s.characterId() + " awakened -> reload " + town + "/" + sector);
      } catch (Throwable e) {
         System.err.println("[awkfix] afterReward " + e);
      }
   }

   /** Phiên vừa được server gửi trạng thái thức tỉnh (IS_AWAKEN=28 / IsOvercome=58) trong lượt trả quest hiện tại. */
   private static final Map<Session, Boolean> AWAKENED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

   /** Đầu Growth.notifyReward: xoá dấu của lượt trước. */
   public static void beginReward(Session s) {
      if (s != null) {
         AWAKENED.remove(s);
      }
   }

   /** Đầu Growth.send(ctx, s, type, value, old): ghi nhận khi trạng thái thức tỉnh 1/2 được bật. */
   public static void state(Session s, int type, long value) {
      if (s != null && (type == 28 || type == 58) && value > 0L) {
         AWAKENED.put(s, Boolean.TRUE);
      }
   }

   private static String questState(Connection c, long cid, String quest) throws Exception {
      try (PreparedStatement ps = c.prepareStatement("SELECT state FROM character_quest WHERE character_id=? AND quest_id=?")) {
         ps.setLong(1, cid);
         ps.setString(2, quest);
         try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
               return null;
            }
            String st = rs.getString(1);
            return "AVAILABLE".equals(st) || "ACCEPTED".equals(st) || "COMPLETABLE".equals(st) ? st : null;
         }
      }
   }

   /** Giống OvercomeGuide.target: đứng trước NPC 1.8 đơn vị theo hướng NPC nhìn. */
   static OvercomeGuide.Target target(Connection c, String npc) throws Exception {
      try (PreparedStatement ps = c.prepareStatement(
         "select v.Id,v.Name_cn,n.Name_cn,v.StartingSectorId,f.Position,f.Direction\n"
            + "from FixedNpcInfo n join StageInfo v on n.VillageId=v.Id and v.StageType='VILLAGE'\n"
            + "join Sector sec on sec._parent_table='StageInfo' and sec._parent_row_id=cast(v.row_id as text) and sec.Id=v.StartingSectorId\n"
            + "join FixedNpc f on f._parent_table='Sector' and f._parent_row_id=cast(sec.row_id as text) and f.Id=n.Id\n"
            + "where n.Id=? order by v.row_id,f.row_id limit 1")) {
         ps.setString(1, npc);
         try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
               return null;
            }
            double[] p = SdbSectorReader.parseVec(rs.getString(5));
            double[] d = SdbSectorReader.parseVec(rs.getString(6));
            if (p == null || p.length != 2 || d == null || d.length != 3) {
               return null;
            }
            return new OvercomeGuide.Target(rs.getString(1), rs.getString(2), rs.getString(3), npc, rs.getString(4),
               (float) (p[0] + d[0] * 1.8), (float) (p[1] + d[2] * 1.8));
         }
      }
   }

   /** Chuỗi UTF-16LE đầu body: u16 số ký tự (gồm \0) rồi dữ liệu. */
   private static String wstr(byte[] b) {
      if (b == null || b.length < 2) {
         return null;
      }
      int n = (b[0] & 0xff) | (b[1] & 0xff) << 8;
      if (2 + n * 2 > b.length) {
         return null;
      }
      String v = new String(b, 2, n * 2, java.nio.charset.StandardCharsets.UTF_16LE);
      int z = v.indexOf('\0');
      return z >= 0 ? v.substring(0, z) : v;
   }
}
