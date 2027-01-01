package org.jfzr.modfix;

import java.util.Map;
import java.util.Set;
import org.jfzr.data.dao.CharacterPromotionDao;

/**
 * Mod "Fix class changer": màn luyện đổi class (RgEvent_*tutorial) gọi NPC minh hoạ bằng SummonMonster,
 * nhưng bảng promotion_trial_mentor chỉ được dựng từ SummonFixedNpc -> server từ chối, NPC đứng yên, quest không chạy.
 * Bổ sung các NPC SummonMonster lấy từ Action/QuestNpc/QuestNpc_Training*.xml của client.
 */
public final class ClassFix {
   /** npc đang ra lệnh gọi (master) -> các NPC được gọi bằng SummonMonster/SummonFixedNpc trong file action của thầy. */
   private static final Map<String, Set<String>> EXTRA = Map.of(
      // Swordsman/Swordswoman (QuestNpc_TrainingBryce.xml): bản nữ gọi 2 đệ tử minh hoạ
      "Quest_TrainingBryce", Set.of("Quest_TrainingF_DoomBlade", "Quest_TrainingF_Gigongsa"),
      // Scythe / Lolita (QuestNpc_TrainingInQ.xml): InQ đổi qua lại dạng thú <-> dạng người
      "QuestNpc_TrainingInQ_Beast", Set.of("QuestNpc_TrainingInQ"),
      "QuestNpc_TrainingInQ", Set.of("QuestNpc_TrainingInQ_Beast", "SkillTrainer04_Class"),
      "Lolita_TrainingInQ_Beast", Set.of("Lolita_TrainingInQ"),
      "Lolita_TrainingInQ", Set.of("Lolita_TrainingInQ_Beast", "SkillTrainer04_Class_Nobleria"));

   /** master -> npc thầy được đặt sẵn trong màn (npc_id ở bảng promotion_trial_mentor) để kiểm tra đúng màn luyện. */
   private static final Map<String, String> ANCHOR = Map.of(
      "QuestNpc_TrainingInQ", "QuestNpc_TrainingInQ_Beast",
      "Lolita_TrainingInQ", "Lolita_TrainingInQ_Beast");

   private ClassFix() {
   }

   /** Đầu CharacterPromotionDao.summonAllowed(stage, npc, trainer): true = cho phép luôn. */
   public static boolean allowed(CharacterPromotionDao dao, String stage, String npc, String trainer) {
      try {
         Set<String> extra = trainer == null || npc == null ? null : EXTRA.get(npc);
         if (extra == null || !extra.contains(trainer)) {
            return false;
         }
         // chỉ ở màn luyện mà thầy này thực sự có trong bảng (gọi lại với trainer=null -> không lặp vào đây)
         boolean ok = dao.summonAllowed(stage, ANCHOR.getOrDefault(npc, npc), null);
         if (ok) {
            System.out.println("[classfix] allow trial NPC stage=" + stage + " master=" + npc + " npc=" + trainer);
         }
         return ok;
      } catch (Throwable t) {
         System.err.println("[classfix] " + t);
         return false;
      }
   }
}
