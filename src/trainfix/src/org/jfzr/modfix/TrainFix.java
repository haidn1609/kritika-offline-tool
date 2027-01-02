package org.jfzr.modfix;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jfzr.data.dao.NpcVitalDao;
import org.jfzr.game.GameContext;
import org.jfzr.protocol.CombatHandler;
import org.jfzr.protocol.NpcSpawnCodec;
import org.jfzr.protocol.Packet;
import org.jfzr.protocol.PacketReader;
import org.jfzr.protocol.PacketWriter;
import org.jfzr.protocol.QuestCodec;
import org.jfzr.session.Session;

/**
 * Mod "Fix training": bảng điều khiển Resistance Training Grounds (stage StageSelectUIType=TRAIN).
 *  - 0x4306 ToServer::ActorSystem::SummonPracticeNpc {NpcId}: sinh quái theo Stage/PracticeStageInfo.xml
 *    tại NpcStartingPosition, trả 0xC551 FromServer::ActorSystem::SummonPracticeNpc {Result}.
 *  - 0xAD1D ToServer::ActorSystem::UnsummonPracticeNpc (Clear Monsters): xoá quái đã gọi (0x4CC0 DestroyActors).
 *  - 0xDBCD ToServer::StageSystem::RenewPractice (Reset Training Grounds, cũng gửi khi vào map):
 *    xoá quái đã gọi + trả 0x6DF5 FromServer::StageSystem::RenewPractice (client tự hồi trạng thái nhân vật).
 */
public final class TrainFix {
   static final int SUMMON = 0x4306, SUMMON_REPLY = 0xC551, UNSUMMON = 0xAD1D, RENEW = 0xDBCD, RENEW_REPLY = 0x6DF5;
   static final int CREATE_NPC = 27988, DESTROY_ACTORS = 19648;

   record Npc(String id, int level, double hpRate) {
   }

   record Spawned(String stage, List<Integer> serials) {
   }

   static volatile Map<String, Npc> npcs;
   static volatile float startX = 32.56F, startZ = 43.06F;
   static volatile String aiScript = "";
   static final Map<String, Long> HP = new HashMap<>();
   static final Map<Session, Spawned> LIVE = new WeakHashMap<>();

   private TrainFix() {
   }

   /** Đầu EnchantEnhancement.handle(GameContext, Session, Packet, GameHandler): true = đã xử lý. */
   public static boolean handle(GameContext ctx, Session s, Packet p) {
      int op = p.opcode();
      if (op != SUMMON && op != UNSUMMON && op != RENEW) {
         return false;
      }
      try {
         if (s.characterId() <= 0 || s.villageEntry() || !practiceStage(ctx, s.currentStage())) {
            return false;
         }
         if (op == SUMMON) {
            summon(ctx, s, QuestCodec.readString(new PacketReader(p.body())));
         } else {
            clear(ctx, s);
            if (op == RENEW) {
               ctx.sendPacket(s, new Packet(RENEW_REPLY, new byte[0]));
               System.out.println("[trainfix] renew practice char=" + s.characterId() + " stage=" + s.currentStage());
            }
         }
         return true;
      } catch (Throwable t) {
         System.err.println("[trainfix] op=" + Integer.toHexString(op) + " " + t);
         if (op == SUMMON) {
            ctx.sendPacket(s, new Packet(SUMMON_REPLY, new PacketWriter().u32(1L).toByteArray()));
            return true;
         }
         return false;
      }
   }

   static boolean practiceStage(GameContext ctx, String stage) throws Exception {
      if (stage == null || stage.isBlank()) {
         return false;
      }
      try (Connection c = ctx.database().open();
            PreparedStatement p = c.prepareStatement("select 1 from StageInfo where Id=? and StageSelectUIType='TRAIN' limit 1")) {
         p.setString(1, stage);
         try (ResultSet r = p.executeQuery()) {
            return r.next();
         }
      }
   }

   static void summon(GameContext ctx, Session s, String npcId) throws Exception {
      Npc n = load(ctx).get(npcId);
      if (n == null) {
         ctx.sendPacket(s, new Packet(SUMMON_REPLY, new PacketWriter().u32(1L).toByteArray()));
         System.out.println("[trainfix] reject summon npc=" + npcId);
         return;
      }
      long hp = maxHp(ctx, s.currentStage(), n);
      int serial = CombatHandler.nextWaveSerial();
      NpcSpawnCodec.CreateNpc npc = new NpcSpawnCodec.CreateNpc(
         n.id(), "NPC", "", "", serial, 0, 0, s.playerSerial(), hp, 0, hp, 0, ThreadLocalRandom.current().nextInt(), n.level(), -1,
         new NpcSpawnCodec.Vec2(startX, startZ), new NpcSpawnCodec.Vec3(-1.0F, 0.0F, 0.0F), new NpcSpawnCodec.Vec3(1.0F, 1.0F, 1.0F),
         new NpcSpawnCodec.Flags(false, false, false, false, false, false, true, false, false, false, false),
         Map.of(), NpcSpawnCodec.Buffs.empty());
      synchronized (LIVE) {
         Spawned sp = LIVE.get(s);
         if (sp == null || !sp.stage().equals(s.currentStage())) {
            sp = new Spawned(s.currentStage(), new ArrayList<>());
            LIVE.put(s, sp);
         }
         sp.serials().add(serial);
      }
      ctx.sendPacket(s, new Packet(SUMMON_REPLY, new PacketWriter().u32(0L).toByteArray()));
      ctx.sendPacket(s, new Packet(CREATE_NPC, NpcSpawnCodec.encode(npc)));
      System.out.println("[trainfix] summon npc=" + n.id() + " lv=" + n.level() + " hp=" + hp + " serial=" + serial + " stage=" + s.currentStage());
   }

   static void clear(GameContext ctx, Session s) {
      Spawned sp;
      synchronized (LIVE) {
         sp = LIVE.remove(s);
      }
      if (sp == null || sp.serials().isEmpty() || !sp.stage().equals(s.currentStage())) {
         return;
      }
      int[] ids = sp.serials().stream().mapToInt(Integer::intValue).toArray();
      CombatHandler.markDestroyed(ids);
      ctx.sendPacket(s, new Packet(DESTROY_ACTORS, CombatHandler.buildDestroyActorsFrame(ids)));
      System.out.println("[trainfix] clear " + ids.length + " practice npc char=" + s.characterId());
   }

   static Path db(GameContext ctx) {
      return Path.of(ctx.config().resourceRoot(), "Common", "Database");
   }

   static String utf16(Path f) throws Exception {
      byte[] b = Files.readAllBytes(f);
      return new String(b, b.length > 1 && b[0] == (byte) 0xFF ? StandardCharsets.UTF_16LE : StandardCharsets.UTF_16);
   }

   static Map<String, Npc> load(GameContext ctx) throws Exception {
      return loadFrom(db(ctx));
   }

   static Map<String, Npc> loadFrom(Path root) throws Exception {
      Map<String, Npc> m = npcs;
      if (m != null) {
         return m;
      }
      synchronized (TrainFix.class) {
         if (npcs != null) {
            return npcs;
         }
         String t = utf16(root.resolve("Stage/PracticeStageInfo.xml"));
         Map<String, Npc> out = new HashMap<>();
         Matcher items = Pattern.compile("<item type=\"Apple::Sdb::PracticeStageInfo::NpcInfo\">(.*?)</item>\\s*(?=<item type=\"Apple::Sdb::PracticeStageInfo::NpcInfo\">|</NpcInfos>)", Pattern.DOTALL).matcher(t);
         while (items.find()) {
            String it = items.group(1);
            String id = attr(it, "NpcId");
            if (id == null || id.isBlank()) {
               continue;
            }
            String lv = attr(it, "OverrideLevel");
            double rate = 1.0;
            Matcher hp = Pattern.compile("value=\"MaxHp\"\\s*/>\\s*<value type=\"float\" value=\"([0-9.]+)\"").matcher(it);
            if (hp.find()) {
               rate = Double.parseDouble(hp.group(1));
            }
            out.put(id, new Npc(id, lv == null ? 1 : Integer.parseInt(lv.trim()), rate > 0 ? rate : 1.0));
         }
         Matcher pos = Pattern.compile("<NpcStartingPosition type=\"float2\" value=\"\\(\\s*([-0-9.]+)\\s*,\\s*([-0-9.]+)\\s*\\)\"").matcher(t);
         if (pos.find()) {
            startX = Float.parseFloat(pos.group(1));
            startZ = Float.parseFloat(pos.group(2));
         }
         String ai = attr(t.substring(Math.max(0, t.indexOf("</NpcInfos>"))), "AiScript");
         aiScript = ai == null ? "" : ai;
         npcs = Map.copyOf(out);
         System.out.println("[trainfix] loaded " + out.size() + " practice npcs start=(" + startX + "," + startZ + ")");
         return npcs;
      }
   }

   static String attr(String xml, String tag) {
      Matcher m = Pattern.compile("<" + tag + " type=\"[^\"]*\" value=\"([^\"]*)\"").matcher(xml);
      return m.find() ? m.group(1) : null;
   }

   /** MaxHp: NpcVitalDao (bảng NpcInfo) -> AbsoulteStatusValue/MaxHp trong NpcList/*.xml của client -> 1e9. */
   static long maxHp(GameContext ctx, String stage, Npc n) {
      long base;
      synchronized (HP) {
         Long v = HP.get(n.id());
         if (v == null) {
            v = 0L;
            try {
               v = new NpcVitalDao(ctx.database()).maximum(n.id(), stage).orElse(0L);
            } catch (Throwable ignored) {
            }
            if (v <= 0) {
               v = xmlHp(ctx, n.id());
            }
            HP.put(n.id(), v);
         }
         base = v;
      }
      if (base <= 0) {
         base = 1_000_000_000L;
      }
      double hp = base * n.hpRate();
      return hp >= 9.0E18 ? 9_000_000_000_000_000_000L : Math.max(1L, (long) hp);
   }

   static long xmlHp(GameContext ctx, String id) {
      return xmlHpFrom(db(ctx), id);
   }

   static long xmlHpFrom(Path root, String id) {
      try (Stream<Path> files = Files.walk(root.resolve("NpcList"))) {
         String key = "value=\"" + id + "\"";
         for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".xml"))::iterator) {
            String t = utf16(f);
            int i = t.indexOf("<Id type=\"wstring\" " + key);
            if (i < 0) {
               continue;
            }
            // cắt tới <Id ...> của NPC kế tiếp để không lấy nhầm MaxHp của NPC khác
            int e = t.indexOf("<Id type=\"wstring\" value=", i + 1);
            String seg = t.substring(i, e > i ? e : t.length());
            Matcher m = Pattern.compile("value=\"MaxHp\"\\s*/>\\s*<value type=\"(?:float|int|int64|uint32)\" value=\"([0-9.eE+]+)\"").matcher(seg);
            if (m.find()) {
               return (long) Math.min(9.0E18, Double.parseDouble(m.group(1)));
            }
            return 0L;
         }
      } catch (Throwable t) {
         System.err.println("[trainfix] hp " + id + " " + t);
      }
      return 0L;
   }
}
