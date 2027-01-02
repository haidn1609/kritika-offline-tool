package org.jfzr.data.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Mod "Fix open card": client (CollectionSystem::OnUseCardItem) chỉ dựng bảng "Use Results" từ map Cards;
 * thẻ có ReDrawTableId bị server đưa riêng vào RedrawCardCollectionCards nên bảng kết quả trống.
 * Thêm các thẻ redraw đó vào Cards với trạng thái như khi đã chốt (đã có: count+n; chưa có: level 0, count n).
 * Chỉ thay đổi gói trả về; DB giữ nguyên, lúc chốt/đổi thẻ server vẫn gửi trạng thái thật.
 */
public final class CardFix {
   private CardFix() {
   }

   /** Chèn sau CardActions.registered(...) trong CardActions.open. */
   public static Map<String, CollectionsPlay.Card> withPending(Map<String, CollectionsPlay.Card> cards, Connection c, long account, List<?> pending) {
      try {
         if (pending == null || pending.isEmpty()) {
            return cards;
         }
         TreeMap<String, Integer> add = new TreeMap<>();
         for (Object o : pending) {
            if (o instanceof CardActions.Pending p) {
               add.merge(p.card(), 1, Integer::sum);
            }
         }
         TreeMap<String, CollectionsPlay.Card> out = new TreeMap<>(cards);
         for (Map.Entry<String, Integer> e : add.entrySet()) {
            CollectionsPlay.Card base = out.get(e.getKey());
            if (base == null) {
               base = current(c, account, e.getKey());
            }
            long count = (long) base.count() + e.getValue();
            out.put(e.getKey(), new CollectionsPlay.Card(base.level(), (int) Math.min(count, Integer.MAX_VALUE)));
         }
         return out;
      } catch (Throwable t) {
         System.err.println("[cardfix] " + t);
         return cards;
      }
   }

   static CollectionsPlay.Card current(Connection c, long account, String card) throws Exception {
      try (PreparedStatement p = c.prepareStatement("select level,count from account_login_card where account_id=? and card_id=?")) {
         p.setLong(1, account);
         p.setString(2, card);
         try (ResultSet r = p.executeQuery()) {
            return r.next() ? new CollectionsPlay.Card(r.getInt(1), r.getInt(2)) : new CollectionsPlay.Card(0, 0);
         }
      }
   }
}
