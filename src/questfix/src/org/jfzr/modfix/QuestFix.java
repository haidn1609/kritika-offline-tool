package org.jfzr.modfix;

/**
 * Mod "Fix crash main quest": client đọc ExpReportData.TotalExp/BaseExp bằng jsoncpp asInt();
 * giá trị >= 0x7fffffff làm client ném runtime_error "integer out of signed integer range" và văng game
 * (vd. quest Rg09Village01_GrowUp_008: 153.579.550 x hệ số EXP 20 = 3.071.591.000).
 * Chỉ kẹp số hiển thị trong báo cáo EXP; EXP thật vẫn cộng đủ ở server.
 */
public final class QuestFix {
   public static final long MAX = 0x7ffffffeL;

   private QuestFix() {
   }

   public static long clamp(long exp) {
      return exp > MAX ? MAX : exp;
   }
}
