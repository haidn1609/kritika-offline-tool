package org.jfzr.protocol;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Mod "Fix pet": dựng gói EventOptionChangePacket (0xABE9) dùng lại schema của AbilityWire (package-private). */
public final class PetFixWire {
   private PetFixWire() {
   }

   public static Packet events(long observerSerial, List<Long> oldSerials, List<Object> newEvents) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("Serial", observerSerial);
      m.put("OldEventOptionSerials", oldSerials.stream().map(v -> (Object) Map.of("Value", v)).toList());
      m.put("NewEventOptions", newEvents);
      return AbilityWire.build(AbilityWire.EVENTS, m, AbilityWire::eventSchema);
   }

   public static final int REQUEST_VERIFY = 0x2765;
   public static final int VERIFY_RESULT = 0x421A;

   /** Đọc RequestVerifyEventOption: [tag][u32 n]{[tag][u32 EventOptionSerial][wstring EventOptionId]}; trả danh sách serial. */
   public static java.util.List<Long> verifySerials(byte[] b) {
      java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN);
      java.util.List<Long> out = new java.util.ArrayList<>();
      bb.getInt();
      long n = Integer.toUnsignedLong(bb.getInt());
      if (n > 64) {
         throw new IllegalArgumentException("too many options " + n);
      }
      for (int i = 0; i < n; i++) {
         bb.getInt();
         out.add(Integer.toUnsignedLong(bb.getInt()));
         int len = Short.toUnsignedInt(bb.getShort());
         bb.position(bb.position() + len * 2);
      }
      return out;
   }

   /** VerifyEventOptionResult { Results: vector<pair<u32 serial, i32 result>> }, result 0 = hợp lệ. */
   public static Packet verifyResult(java.util.List<Long> serials) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("Results", serials.stream().map(v -> (Object) Map.of("Value", Map.of("Key", v, "Value", 0))).toList());
      return AbilityWire.build(VERIFY_RESULT, m, w -> w.objects("Results", "pair", p -> {
         p.u32("Key");
         p.i32("Value");
      }));
   }
}
