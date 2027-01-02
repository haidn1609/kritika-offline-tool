package org.jfzr.modfix;

/**
 * Mod "Fix add skill point awk": cho phép cộng điểm cho cả 2 nhánh thức tỉnh của một skill
 * (bản *_Awaken và bản Event*). Server gốc chặn ở AwakeningChoice.check ("Conflicting awakening choices").
 */
public final class AwkPoint {
   private AwkPoint() {
   }

   /** Đầu AwakeningChoice.check: true = bỏ qua kiểm tra chọn nhánh. */
   public static boolean allowBoth() {
      return true;
   }
}
