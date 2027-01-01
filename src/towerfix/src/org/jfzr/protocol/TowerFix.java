package org.jfzr.protocol;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import org.jfzr.data.dao.CharacterDao;
import org.jfzr.data.dao.Identification;
import org.jfzr.data.dao.RewardInventory;
import org.jfzr.data.dao.StageSettlementDao;
import org.jfzr.feature.BackpackSender;
import org.jfzr.feature.FeatureDb;
import org.jfzr.game.ClearCare;
import org.jfzr.game.GameContext;
import org.jfzr.game.StageServiceNpcSync;
import org.jfzr.session.Session;

/**
 * Mod "Fix tower reward": các map GRADED_REWARD (mê cung tháp RgSp_St01..04) gửi
 * ToServer::StageSystem::RequestGradedReward (0x7408) sau khi hạ boss, server gốc bỏ qua
 * nên client không hiện bảng tổng kết và không thoát được. Ở đây: quay thưởng cho mỗi tầng đã
 * qua, cộng vào túi, rồi trả FromServer::StageSystem::GradedRewardStageEnd (0x33B0).
 */
public final class TowerFix {
   static final int REQUEST = 0x7408;
   static final int STAGE_END = OpcodeHash.hash16("D5883D422AD022242925332EB34ED338");
   static final String ITEM_TYPE = "FromServer::StageSystem::GradedRewardStageEnd::RewardItem";
   static final List<String> GRADES = List.of("LOW", "MIDDLE", "HIGH", "RARE", "LEGENDARY", "MYTH", "HEAVEN");

   private TowerFix() {
   }

   /** Gọi ở đầu TowerFlow.handle; true = đã xử lý gói. */
   public static boolean handle(GameContext ctx, Session s, Packet p) {
      if (ctx == null || s == null || p == null || p.opcode() != REQUEST) {
         return false;
      }
      try {
         run(ctx, s);
      } catch (Throwable e) {
         System.out.println("[towerfix] graded reward failed: " + e);
         e.printStackTrace(System.out);
      }
      return true;
   }

   static void run(GameContext ctx, Session s) throws Exception {
      String stage = s.currentStage();
      String runId = s.dungeonRunId();
      if (s.characterId() <= 0 || s.villageEntry() || stage == null || stage.isBlank() || runId == null || runId.isBlank()) {
         return;
      }
      if (!CombatHandler.settlementDone()) {
         System.out.println("[towerfix] RequestGradedReward before boss clear, ignored: " + stage);
         return;
      }
      int max;
      try (Connection c = ctx.database().open()) {
         max = maxRewards(c, stage);
      }
      if (max <= 0) {
         return;
      }
      StageSettlementDao dao = new StageSettlementDao(ctx.database());
      StageSettlementDao.Run main = dao.find(s.characterId(), runId);
      String difficulty = ctx.stageLicenses().difficulty(s.dungeonDifficulty());
      String rank = main == null ? dao.defaultRank() : main.rank();
      int floors = Math.max(1, Math.min(max, Math.min(16, cleared(ctx, s, stage))));
      String gradedId = runId + "#graded";
      StageSettlementDao.Run g = dao.prepare(s.characterId(), gradedId, stage, difficulty, rank, floors);

      CharacterDao.Character ch = ctx.characters().findById(s.characterId());
      List<FeatureDb.InventoryChange> changes = new ArrayList<>();
      long[] gold = new long[]{0L, 0L};
      String code = g.chosenIndex() != null ? "REPLAY" : grant(ctx, s.characterId(), gradedId, runId, g, changes, gold);
      if (code.equals("INVENTORY_FULL")) {
         ctx.sendPacket(s, new Packet(3695, RoleListBuilder.wstr("Not enough inventory space. Please clear your inventory and try again.")));
         return;
      }
      for (FeatureDb.InventoryChange c : changes) {
         ctx.sendPacket(s, new Packet(60812, BackpackSender.buildAcquired(c)));
      }
      if (gold[1] != gold[0]) {
         ctx.sendRaw(s, new Packet(9317, ProgressionSync.playerInfo(ch.name(), 3, gold[1], gold[0], 1)));
      }
      long exp = runExp(ctx, s.characterId(), runId);
      ctx.sendPacket(s, new Packet(STAGE_END, encode(ch.name(), ch.classId(), floors, exp, g)));
      StageServiceNpcSync.publish(ctx, s);
      System.out.println("[towerfix] char=" + s.characterId() + " stage=" + stage + " floors=" + floors + " " + code
         + " items=" + changes.size() + " gold+" + (gold[1] - gold[0]));
   }

   static int maxRewards(Connection c, String stage) throws Exception {
      try (PreparedStatement ps = c.prepareStatement(
            "SELECT g.MaximumRewardCount FROM StageInfo t JOIN GradedRewardInfo g ON g.Id=t.GradedRewardId AND COALESCE(g._parent_row_id,'0')='0' "
               + "WHERE t.Id=? AND t.StageRewardType='GRADED_REWARD' ORDER BY t.row_id,g.row_id LIMIT 1")) {
         ps.setString(1, stage);
         try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
         }
      }
   }

   static int cleared(GameContext ctx, Session s, String stage) {
      int n = 0;
      for (String sec : ctx.stageInfos().sectors(stage)) {
         if (sec.equals(s.combatSector()) || s.clearedSectors().contains(stage + "/" + sec)) {
            n++;
         }
      }
      return n;
   }

   static long runExp(GameContext ctx, long id, String runId) {
      try (Connection c = ctx.database().open();
           PreparedStatement ps = c.prepareStatement("SELECT COALESCE(SUM(amount),0) FROM monster_exp_death WHERE character_id=? AND run_id=?")) {
         ps.setLong(1, id);
         ps.setString(2, runId);
         try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0L;
         }
      } catch (Exception e) {
         return 0L;
      }
   }

   static long goldOf(Connection c, long id) throws Exception {
      try (PreparedStatement ps = c.prepareStatement("SELECT gold FROM game_character WHERE id=?")) {
         ps.setLong(1, id);
         try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
               throw new IllegalStateException("character missing");
            }
            return rs.getLong(1);
         }
      }
   }

   /** Cộng phần thưởng đầu tiên của mỗi "thẻ" (= mỗi tầng) vào nhân vật, trong một giao dịch. */
   static String grant(GameContext ctx, long id, String gradedId, String runId, StageSettlementDao.Run g,
                       List<FeatureDb.InventoryChange> out, long[] gold) throws Exception {
      try (Connection c = ctx.database().open(); Statement st = c.createStatement()) {
         st.execute("PRAGMA busy_timeout=5000");
         st.execute("BEGIN IMMEDIATE");
         try {
            long before = goldOf(c, id);
            long add = 0L;
            List<FeatureDb.InventoryChange> changes = new ArrayList<>();
            for (StageSettlementDao.Card card : g.cards()) {
               if (card.rewards().isEmpty()) {
                  continue;
               }
               StageSettlementDao.Reward r = card.rewards().get(0);
               if (r.kind().equals("GOLD")) {
                  add = Math.addExact(add, r.gold());
               } else if (!r.kind().equals("NONE")) {
                  List<FeatureDb.InventoryChange> got = RewardInventory.give(c, id, r.itemId(), r.count());
                  changes.addAll(got);
                  for (FeatureDb.InventoryChange ic : got) {
                     if (r.grade() != null && !r.grade().isBlank()) {
                        try (PreparedStatement ps = c.prepareStatement("UPDATE character_inventory SET grade=? WHERE id=? AND character_id=?")) {
                           ps.setString(1, r.grade());
                           ps.setLong(2, ic.item().id());
                           ps.setLong(3, id);
                           ps.executeUpdate();
                        }
                     }
                     for (Entry<String, Double> e : r.statuses().entrySet()) {
                        try (PreparedStatement ps = c.prepareStatement(
                              "INSERT OR REPLACE INTO equipment_instance_status(instance_id,kind,status_key,value,source) VALUES(?,'STATUS',?,?,'stage-settlement')")) {
                           ps.setLong(1, ic.item().id());
                           ps.setString(2, e.getKey());
                           ps.setDouble(3, e.getValue());
                           ps.executeUpdate();
                        }
                     }
                  }
               }
            }
            long after = ClearCare.credit(before, add, c, id, gradedId);
            try (PreparedStatement ps = c.prepareStatement("UPDATE game_character SET gold=? WHERE id=?")) {
               ps.setLong(1, after);
               ps.setLong(2, id);
               ps.executeUpdate();
            }
            // đánh dấu đã nhận: run xếp hạng + run thường (để hiện NPC dịch vụ / cho phép về làng)
            for (String rid : new String[]{gradedId, runId}) {
               try (PreparedStatement ps = c.prepareStatement(
                     "UPDATE stage_settlement_run SET chosen_index=0,claimed_at=CURRENT_TIMESTAMP WHERE character_id=? AND run_id=? AND chosen_index IS NULL")) {
                  ps.setLong(1, id);
                  ps.setString(2, rid);
                  ps.executeUpdate();
               }
            }
            Identification.drops(c, id, changes);
            st.execute("COMMIT");
            out.addAll(changes);
            gold[0] = before;
            gold[1] = after;
            return "OK";
         } catch (RewardInventory.Full full) {
            st.execute("ROLLBACK");
            return "INVENTORY_FULL";
         } catch (Exception e) {
            st.execute("ROLLBACK");
            throw e;
         }
      }
   }

   static int grade(String g) {
      int i = g == null ? -1 : GRADES.indexOf(g.trim().toUpperCase(java.util.Locale.ROOT));
      return Math.max(0, i);
   }

   /** GradedRewardStageEnd: MvpPlayerId, MvpPlayerClass, ClearedSectorCount, Exps, SectorRewardItems. */
   static byte[] encode(String name, int cls, int floors, long exp, StageSettlementDao.Run g) {
      List<Map<String, Object>> items = new ArrayList<>();
      for (StageSettlementDao.Card card : g.cards()) {
         if (card.rewards().isEmpty()) {
            continue;
         }
         StageSettlementDao.Reward r = card.rewards().get(0);
         if (r.kind().equals("NONE")) {
            continue;
         }
         boolean isGold = r.kind().equals("GOLD");
         Map<String, Object> it = new LinkedHashMap<>();
         it.put("Id", isGold ? "Gold" : r.itemId());
         it.put("Grade", (long)(isGold ? 0 : grade(r.grade())));
         it.put("Count", (long)Math.min(Integer.MAX_VALUE, isGold ? r.gold() : r.count()));
         items.add(Map.of("Value", it));
      }
      Map<String, Object> pair = new LinkedHashMap<>();
      pair.put("Key", name);
      pair.put("Value", items);
      Map<String, Object> expPair = new LinkedHashMap<>();
      expPair.put("Key", name);
      expPair.put("Value", (long)Math.min(Integer.MAX_VALUE, Math.max(0L, exp)));
      Map<String, Object> v = new LinkedHashMap<>();
      v.put("MvpPlayerId", name);
      v.put("MvpPlayerClass", (long)cls);
      v.put("ClearedSectorCount", (long)floors);
      v.put("Exps", List.of(expPair));
      v.put("SectorRewardItems", List.of(Map.of("Value", pair)));
      NativeWireCodec.Wire w = new NativeWireCodec.Wire(null, v);
      w.string("MvpPlayerId");
      w.u32("MvpPlayerClass");
      w.i32("ClearedSectorCount");
      w.list("Exps", 52878, e -> {
         e.string("Key");
         e.i32("Value");
      });
      w.list("SectorRewardItems", 14652, e -> e.object("Value", "item_" + e.index, 45978, kv -> {
         kv.string("Key");
         kv.list("Value", "value", 14652, x -> x.object("Value", "item_" + x.index, NativeWireCodec.hash(ITEM_TYPE), ri -> {
            ri.string("Id");
            ri.u32("Grade");
            ri.i32("Count");
         }));
      }));
      w.finish();
      return w.out.toByteArray();
   }
}
