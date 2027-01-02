package org.jfzr.feature;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jfzr.data.dao.CharacterDao;
import org.jfzr.data.dao.QuestRulesDao;
import org.jfzr.game.GameContext;
import org.jfzr.protocol.Packet;
import org.jfzr.protocol.ProgressionSync;
import org.jfzr.session.Session;

/**
 * Mod "Fix use imprint item":
 * - Use75 nhận thêm hiệu ứng ADD_IMPRINTING_COIN (Imprint Coin -> cộng ImprintingCoinCount).
 * - Đầu Use75.use: gắn lại accountId của session theo nhân vật đang chọn (sau khi đổi kênh session
 *   chỉ còn characterId nên Roster.owner báo "character not selected" khi dùng scroll imprint).
 */
public final class ImpFix {
   static final String COIN = "ADD_IMPRINTING_COIN";

   private ImpFix() {
   }

   /** Thay cho effects.contains(x) trong Use75.find. */
   public static boolean contains(Set<?> effects, Object effect) {
      return effects.contains(effect) || COIN.equals(effect);
   }

   public static boolean handles(String effect) {
      return COIN.equals(effect);
   }

   /** Đầu Use75.use. */
   public static void owner(GameContext ctx, Session s) {
      try {
         int cid = s.characterId();
         if (cid <= 0) {
            return;
         }
         CharacterDao.Character ch = ctx.characters().findById(cid);
         if (ch != null && ch.accountId() > 0 && s.accountId() != ch.accountId()) {
            s.accountId(ch.accountId());
            System.out.println("[impfix] session accountId restored char=" + cid + " account=" + ch.accountId());
         }
      } catch (Throwable t) {
         System.err.println("[impfix] owner " + t);
      }
   }

   static int coins(Connection c, long cid) throws SQLException {
      try (PreparedStatement p = c.prepareStatement(
            "SELECT value FROM character_protocol_value WHERE character_id=? AND scope='Dynamic' AND field_path='ImprintingCoinCount' UNION ALL SELECT value FROM role_protocol_default WHERE scope='Dynamic' AND field_path='ImprintingCoinCount' LIMIT 1")) {
         p.setLong(1, cid);
         try (ResultSet r = p.executeQuery()) {
            return r.next() ? Integer.parseInt(r.getString(1).trim()) : 0;
         }
      }
   }

   /** Đầu Use75.apply khi effect == ADD_IMPRINTING_COIN (đang trong transaction của Use75). */
   public static String apply(Connection c, GameContext ctx, Session s, QuestRulesDao.Value use, List<Runnable> after) throws Exception {
      Map<String, String> params = use.child("Params").pairs();
      String v = params.get("ImprintingCoinCount");
      int add = v == null ? 0 : Integer.parseInt(v.trim());
      Use75.check(add > 0 && params.size() == 1, "UNVERIFIED_EFFECT");
      long cid = s.characterId();
      int before = coins(c, cid);
      int now = Math.addExact(before, add);
      try (PreparedStatement p = c.prepareStatement(
            "INSERT INTO character_protocol_value(character_id,scope,field_path,value_type,value,source) VALUES(?,'Dynamic','ImprintingCoinCount','integer',?,'item-imprint') ON CONFLICT(character_id,scope,field_path) DO UPDATE SET value_type=excluded.value_type,value=excluded.value,source=excluded.source")) {
         p.setLong(1, cid);
         p.setString(2, Integer.toString(now));
         if (p.executeUpdate() != 1) {
            throw new SQLException("imprint coin write");
         }
      }
      after.add(() -> {
         CharacterDao.Character ch = ctx.characters().findById(cid);
         if (ch != null) {
            // 9317 PlayerInfo field 51 = ImprintingCoinCount (giống Imprint.notify)
            ctx.sendRaw(s, new Packet(9317, ProgressionSync.playerInfo(ch.name(), 51, now, before, 8)));
         }
      });
      return "imprint_coin+" + add + "=" + now;
   }
}
