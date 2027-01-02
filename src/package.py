# Đóng gói ModTool + mod EngSub vào D:\game\jifeng\tool
import os,shutil,hashlib,sys,subprocess;sys.stdout.reconfigure(encoding='utf-8')
G='D:/game/jifeng'; B='D:/game/_jf_work/backup'; OUT='D:/game/jifeng/tool'; M=OUT+'/mods/engsub'
def md5(p): return hashlib.md5(open(p,'rb').read()).hexdigest()
if os.path.exists(M): shutil.rmtree(M)
os.makedirs(M+'/files',exist_ok=True)
# (đường dẫn trong game, bản gốc để kiểm tra)
items=[]
for f in sorted(os.listdir(B+'/GuideBook')): items.append(('Resource/AppleMain/GuideBook/'+f, B+'/GuideBook/'+f))
for f in sorted(os.listdir(B+'/UI2')): items.append(('Resource/AppleMain/UI2/'+f, B+'/UI2/'+f))
for f in sorted(os.listdir(B+'/Database')): items.append(('Resource/Common/Database/'+f, B+'/Database/'+f))
items+= [('Resource/Common/Database/FontConfig_en-EN.txt',None),
         ('bin32/JFZRLauncher.exe',B+'/bin32/JFZRLauncher.exe'),
         ('bin32/ser/app/server.jar',B+'/server.jar'),
         ('启动器.exe',B+'/启动器.exe'),('必读.txt',B+'/必读.txt')]
orig=[]
for rel,o in items:
    dst=M+'/files/'+rel; os.makedirs(os.path.dirname(dst),exist_ok=True)
    # launcher / server.jar: dùng bản EN sạch (bản trong game có thể đã bị mod playbtn / invfix vá)
    CLEAN={'启动器.exe':'D:/game/_jf_work/modtool/launcher_en.exe','bin32/ser/app/server.jar':'D:/game/_jf_work/server_en2.jar'}
    shutil.copy2(CLEAN.get(rel,G+'/'+rel),dst)
    if o: orig.append(rel+'|'+md5(o))
open(M+'/originals.txt','w',encoding='utf-8').write('\n'.join(orig)+'\n')
shutil.copy2('en.db',M+'/data.db'); shutil.copy2('icon_engsub.png',M+'/icon.png')
open(M+'/mod.ini','w',encoding='utf-8').write('''name=English Subtitles
desc=English translation for game client, launcher, server and Cash Shop.
tag=Mod
order=1
version=1.0.1
icon=icon.png
db=bin32/ser/data/jfzr.db
game_md5=%s
game_version=1.6.0.0
''' % md5(G+'/bin32/JFZR.exe'))
LOC='  </publisher_tencent>\n  <locale>\n    <languageCode value="en-EN" />\n    <localefilename value="database/fontconfig.txt" />\n  </locale>'
P=[('bin32/systemconfig.xml;bin32/systemconfig.live.xml;bin32/systemconfig.localtest.xml;bin32/systemconfig.launcher.xml','  </publisher_tencent>\n  <antihacking>',LOC+'\n  <antihacking>'),
   ('bin32/systemconfig.xml;bin32/systemconfig.live.xml;bin32/systemconfig.localtest.xml;bin32/systemconfig.launcher.xml','<title value="疾风之刃" />','<title value="Kritika Online" />'),
   ('bin32/WorldList.live.xml','value="疾风之刃"','value="Kritika Online"'),
   ('bin32/WorldList.xml;bin32/worldlist.localtest.xml;bin32/option.xml','value="一区 完美世界"','value="Server 1 - Perfect World"'),
   ('bin32/run-live.bat','start "疾风之刃"','start "Kritika Online"'),
   ('bin32/ser/config.properties','world.name=一区 完美世界','world.name=Server 1 - Perfect World')]
with open(M+'/patches.txt','w',encoding='utf-8') as f:
    f.write('# Thay chuỗi trong file cấu hình (tự đảo ngược khi Roll Back)\n')
    for fs,a,b in P: f.write('@file %s\n@find\n%s\n@replace\n%s\n@end\n\n'%(fs,a,b))
TEST="""(source = 'GenericTest' OR product_id LIKE 'Test\\_%' ESCAPE '\\' OR item_id LIKE 'Test\\_%' ESCAPE '\\'
  OR item_row_id IN (SELECT row_id FROM ItemInfo WHERE src_file LIKE '%Test\\_%' ESCAPE '\\'))"""
open(M+'/apply.sql','w',encoding='utf-8').write(f"""-- EngSub: dữ liệu tiếng Anh trong jfzr.db (src = data.db của mod)
CREATE TABLE IF NOT EXISTS modtool_engsub_cash AS SELECT id, product_name, on_shelf FROM cash_product;
CREATE TABLE IF NOT EXISTS modtool_engsub_dpp AS SELECT oid_product, product_name FROM direct_purchase_product;
CREATE TABLE IF NOT EXISTS modtool_engsub_gwp AS SELECT window, pkg, name, memo FROM gift_window_package;
CREATE TABLE IF NOT EXISTS modtool_engsub_lc AS SELECT id, title FROM login_channel;
CREATE TABLE IF NOT EXISTS text_en(key TEXT PRIMARY KEY, en TEXT NOT NULL) WITHOUT ROWID;
INSERT OR REPLACE INTO text_en(key, en) SELECT key, en FROM src.text_en;
UPDATE cash_product SET product_name = (SELECT t.en FROM ItemInfo i JOIN text_en t ON t.key = i.Name WHERE i.row_id = cash_product.item_row_id)
 WHERE EXISTS (SELECT 1 FROM ItemInfo i JOIN text_en t ON t.key = i.Name WHERE i.row_id = cash_product.item_row_id AND t.en <> '');
UPDATE cash_product SET on_shelf = 0 WHERE on_shelf = 1 AND {TEST};
UPDATE direct_purchase_product SET product_name = (SELECT en FROM src.name_map WHERE zh = product_name) WHERE product_name IN (SELECT zh FROM src.name_map);
UPDATE gift_window_package SET name = (SELECT en FROM src.name_map WHERE zh = name) WHERE name IN (SELECT zh FROM src.name_map);
UPDATE gift_window_package SET memo = (SELECT en FROM src.name_map WHERE zh = memo) WHERE memo IN (SELECT zh FROM src.name_map);
UPDATE login_channel SET title = (SELECT en FROM src.name_map WHERE zh = title) WHERE title IN (SELECT zh FROM src.name_map);
""")
open(M+'/rollback.sql','w',encoding='utf-8').write("""-- EngSub: khôi phục dữ liệu gốc
UPDATE cash_product SET product_name = (SELECT b.product_name FROM modtool_engsub_cash b WHERE b.id = cash_product.id),
  on_shelf = (SELECT b.on_shelf FROM modtool_engsub_cash b WHERE b.id = cash_product.id)
 WHERE id IN (SELECT id FROM modtool_engsub_cash);
UPDATE direct_purchase_product SET product_name = (SELECT b.product_name FROM modtool_engsub_dpp b WHERE b.oid_product = direct_purchase_product.oid_product)
 WHERE oid_product IN (SELECT oid_product FROM modtool_engsub_dpp);
UPDATE gift_window_package SET name = (SELECT b.name FROM modtool_engsub_gwp b WHERE b.window = gift_window_package.window AND b.pkg = gift_window_package.pkg),
  memo = (SELECT b.memo FROM modtool_engsub_gwp b WHERE b.window = gift_window_package.window AND b.pkg = gift_window_package.pkg)
 WHERE EXISTS (SELECT 1 FROM modtool_engsub_gwp b WHERE b.window = gift_window_package.window AND b.pkg = gift_window_package.pkg);
UPDATE login_channel SET title = (SELECT b.title FROM modtool_engsub_lc b WHERE b.id = login_channel.id) WHERE id IN (SELECT id FROM modtool_engsub_lc);
DROP TABLE IF EXISTS text_en;
DROP TABLE IF EXISTS modtool_engsub_cash;
DROP TABLE IF EXISTS modtool_engsub_dpp;
DROP TABLE IF EXISTS modtool_engsub_gwp;
DROP TABLE IF EXISTS modtool_engsub_lc;
""")
shutil.copy2('ModTool.exe',OUT+'/ModTool.exe')
open(OUT+'/README.txt','w',encoding='utf-8').write('''Mod Tool for jifeng (Kritika)

1. Close the game, launcher (启动器.exe) and server.
2. Run ModTool.exe.
3. Choose your game folder (the folder containing bin32 and Resource), e.g. D:\\game\\jifeng
4. Turn on the mods you want (turn off = remove), then click "Start" to apply them.
5. Open the game with the launcher (启动器.exe) as usual.

"Roll Back" restores the original files. Backups are stored in <game folder>\\.modtool
The tool checks for updates (tool, mods, fixes) on start-up. Click "Update now" on the
yellow bar to install them.
Requires Windows 10/11 (.NET Framework 4.x is built in).
''')
tot=sum(os.path.getsize(os.path.join(d,f)) for d,_,fs in os.walk(OUT) for f in fs)
print(len(items),'files; tool size %.1f MB'%(tot/1e6))

# ---- Mod 2: Changer status play btn (vá launcher bằng hook) ----
PB=OUT+'/mods/playbtn'; SRC='D:/game/_jf_work/modtool/playbtn'
if os.path.exists(PB): shutil.rmtree(PB)
os.makedirs(PB)
for f in ['PlayBtnPatch.exe','dnlib.dll','icon.png']: shutil.copy2(SRC+'/'+f, PB+'/'+f)
open(PB+'/mod.ini','w',encoding='utf-8').write('''name=Changer status play btn
desc=Launcher: the Play button is disabled and shows "Game running" while JFZR.exe is running.
tag=Launcher
order=2
version=1.0.1
icon=icon.png
hook=PlayBtnPatch.exe
min_tool=1.3.1
''')
print('playbtn mod ok')

# ---- Mod 3: Fix expand inventory (vá server.jar bằng hook) ----
IF=OUT+'/mods/invfix'; SRC='D:/game/_jf_work/modtool/invfix'
if os.path.exists(IF): shutil.rmtree(IF)
os.makedirs(IF)
for f in ['InvFixPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, IF+'/'+f)
open(IF+'/mod.ini','w',encoding='utf-8').write('''name=Fix expand inventory
desc=Server: expanded inventory rows (level or cash) work immediately, and switching characters no longer shows another character's items, and the Costume tab holds all 5 pages (320 slots, no more "Inventory is full" while it still has free slots). Close the server before Start.
tag=Fix
order=3
version=1.0.2
icon=icon.png
hook=InvFixPatch.exe
min_tool=1.3.1
''')
print('invfix mod ok')

# ---- Mod 4: Fix pet (vá server.jar bằng hook, khung chung jarhook) ----
PF=OUT+'/mods/petfix'; SRC='D:/game/_jf_work/modtool/petfix'
if os.path.exists(PF): shutil.rmtree(PF)
os.makedirs(PF)
for f in ['PetFixPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, PF+'/'+f)
open(PF+'/mod.ini','w',encoding='utf-8').write('''name=Fix pet
desc=Server: both equipped pets appear (village and dungeon) and get their skills back (summon skill with normal cooldown, passive EXP bonus, auto-loot ON/OFF toggle in the pet panel). Close the server before Start.
tag=Fix
order=4
version=1.0.6
icon=icon.png
hook=PetFixPatch.exe
min_tool=1.3.1
''')
print('petfix mod ok')

# ---- Mod 5: Cogwheel's Gear Labyrinth (kênh Type11 -> trại Neverway, vá server.jar bằng hook) ----
CW=OUT+'/mods/cogwheel'; SRC='D:/game/_jf_work/modtool/cogwheel'
if os.path.exists(CW): shutil.rmtree(CW)
os.makedirs(CW)
for f in ['CogwheelPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, CW+'/'+f)
open(CW+'/mod.ini','w',encoding='utf-8').write('''name=Cogwheel's Gear Labyrinth
desc=Server: adds the "Cogwheel's Gear Labyrinth" channel (Lv 15+). Switching to it takes you to the Neverway camp with its own maps, NPCs and unlock quests. Close the server before Start.
tag=Mod
order=5
version=1.0.4
icon=icon.png
hook=CogwheelPatch.exe
min_tool=1.3.1
''')
print('cogwheel mod ok')

# ---- Mod 6: Fix class changer (cho phép NPC minh hoạ SummonMonster ở màn luyện đổi class, vá server.jar bằng hook) ----
CF=OUT+'/mods/classfix'; SRC='D:/game/_jf_work/modtool/classfix'
if os.path.exists(CF): shutil.rmtree(CF)
os.makedirs(CF)
for f in ['ClassFixPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, CF+'/'+f)
open(CF+'/mod.ini','w',encoding='utf-8').write('''name=Fix class changer
desc=Server: the class change training quests now run for every class (Swordswoman, Reaper and Prodigy trainers no longer freeze) - the trainer's demonstration NPCs are allowed to spawn. Close the server before Start.
tag=Fix
order=6
version=1.0.1
icon=icon.png
hook=ClassFixPatch.exe
min_tool=1.3.1
''')
print('classfix mod ok')

# ---- Mod 7: Fix awk (nút "Approach the NPC" của popup thức tỉnh 1 dịch chuyển tới Tuval, vá server.jar bằng hook) ----
AW=OUT+'/mods/awkfix'; SRC='D:/game/_jf_work/modtool/awkfix'
if os.path.exists(AW): shutil.rmtree(AW)
os.makedirs(AW)
for f in ['AwkFixPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, AW+'/'+f)
open(AW+'/mod.ini','w',encoding='utf-8').write('''name=Fix awk
desc=Server: the "Approach the NPC" button of the "Awakening quest available!" popup now teleports you to Tuval in Opportunity Bay, and the Awakening / Second Awakening skills unlock right after the final quest is turned in (no relog needed). Close the server before Start.
tag=Fix
order=7
version=1.0.2
icon=icon.png
hook=AwkFixPatch.exe
min_tool=1.3.1
''')
print('awkfix mod ok')

# ---- Mod 8: Fix tower reward (bảng tổng kết GRADED_REWARD của mê cung tháp RgSp, vá server.jar bằng hook) ----
TW=OUT+'/mods/towerfix'; SRC='D:/game/_jf_work/modtool/towerfix'
if os.path.exists(TW): shutil.rmtree(TW)
os.makedirs(TW)
for f in ['TowerFixPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, TW+'/'+f)
open(TW+'/mod.ini','w',encoding='utf-8').write('''name=Fix tower reward
desc=Server: after the boss of a Cogwheel tower labyrinth (e.g. Mad Girl's Labyrinth) the floor clear reward board now appears, the rewards are added to your inventory and you can leave the map again instead of being stuck. Close the server before Start.
tag=Fix
order=8
version=1.0.1
icon=icon.png
hook=TowerFixPatch.exe
min_tool=1.3.1
''')
print('towerfix mod ok')

# ---- Mod 9: Fix add skill point awk (cho cộng điểm cả 2 nhánh thức tỉnh: vá server.jar + SkillPopup.swf bằng hook) ----
AP=OUT+'/mods/awkpoint'; SRC='D:/game/_jf_work/modtool/awkpoint'
if os.path.exists(AP): shutil.rmtree(AP)
os.makedirs(AP)
for f in ['AwkPointPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, AP+'/'+f)
open(AP+'/mod.ini','w',encoding='utf-8').write('''name=Fix add skill point awk
desc=Server + client: you can put Awakening points into both paths of an Awakening skill (the other path is no longer locked with an X). Close the server and the game before Start.
tag=Fix
order=9
version=1.0.1
icon=icon.png
hook=AwkPointPatch.exe
min_tool=1.3.1
''')
print('awkpoint mod ok')

# ---- Mod 10: Fix use imprint item (Imprint Coin + scroll imprint dùng được, vá server.jar bằng hook) ----
IF=OUT+'/mods/impfix'; SRC='D:/game/_jf_work/modtool/impfix'
if os.path.exists(IF): shutil.rmtree(IF)
os.makedirs(IF)
for f in ['ImpFixPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, IF+'/'+f)
open(IF+'/mod.ini','w',encoding='utf-8').write('''name=Fix use imprint item
desc=Server: Imprint Coins and imprint scrolls can be used from the inventory again (coins are added to your imprint coin count, scrolls give an imprint). Fixes "This consumable's special use flow is not supported yet". Close the server before Start.
tag=Fix
order=10
version=1.0.1
icon=icon.png
hook=ImpFixPatch.exe
min_tool=1.3.1
''')
print('impfix mod ok')

# ---- Mod 11: Fix crash main quest (kẹp EXP trong báo cáo ExpReportData < 2^31 để client không văng, vá server.jar bằng hook) ----
QF=OUT+'/mods/questfix'; SRC='D:/game/_jf_work/modtool/questfix'
if os.path.exists(QF): shutil.rmtree(QF)
os.makedirs(QF)
for f in ['QuestFixPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, QF+'/'+f)
open(QF+'/mod.ini','w',encoding='utf-8').write('''name=Fix crash main quest
desc=Server: the game no longer crashes when a quest (e.g. batch completing main quests) rewards more than 2,147,483,647 EXP with a high EXP rate. Only the EXP number shown in the report is capped; the real EXP is still granted. Close the server before Start.
tag=Fix
order=11
version=1.0.1
icon=icon.png
hook=QuestFixPatch.exe
min_tool=1.3.1
''')
print('questfix mod ok')

# ---- Mod 12: Fix open card (bảng "Use Results" khi mở gói thẻ hiện cả thẻ redraw, vá server.jar bằng hook) ----
CD=OUT+'/mods/cardfix'; SRC='D:/game/_jf_work/modtool/cardfix'
if os.path.exists(CD): shutil.rmtree(CD)
os.makedirs(CD)
for f in ['CardFixPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, CD+'/'+f)
open(CD+'/mod.ini','w',encoding='utf-8').write('''name=Fix open card
desc=Server: the "Use Results" board after opening a card pack now shows the cards you drew instead of empty slots (cards that can be redrawn were missing from the board). The cards you get do not change. Close the server before Start.
tag=Fix
order=12
version=1.0.1
icon=icon.png
hook=CardFixPatch.exe
min_tool=1.3.1
''')
print('cardfix mod ok')

# ---- Mod 13: Fix training (Summon Monster / Clear Monsters / Reset Training Grounds trong bãi tập, vá server.jar bằng hook) ----
CD=OUT+'/mods/trainfix'; SRC='D:/game/_jf_work/modtool/trainfix'
if os.path.exists(CD): shutil.rmtree(CD)
os.makedirs(CD)
for f in ['TrainFixPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, CD+'/'+f)
open(CD+'/mod.ini','w',encoding='utf-8').write('''name=Fix training
desc=Server: in the Training Grounds, Summon Monster now spawns the monster picked in the Monster List, Clear Monsters removes them, and Reset Training Grounds works. Close the server before Start.
tag=Fix
order=13
version=1.0.1
icon=icon.png
hook=TrainFixPatch.exe
min_tool=1.3.1
''')
print('trainfix mod ok')

# ---- Mod 14: Fix buff/debuff (trả Both::BuffSystem::AddBuff cho RequestAddBuff, vá server.jar bằng hook) ----
CD=OUT+'/mods/bufffix'; SRC='D:/game/_jf_work/modtool/bufffix'
if os.path.exists(CD): shutil.rmtree(CD)
os.makedirs(CD)
for f in ['BuffFixPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, CD+'/'+f)
open(CD+'/mod.ini','w',encoding='utf-8').write('''name=Fix buff/debuff
desc=Server: buffs and debuffs now apply again - from skills, transform, mount, items, equipment passives and monster attacks (the server never confirmed the client's buff requests). Close the server before Start.
tag=Fix
order=14
version=1.0.2
icon=icon.png
hook=BuffFixPatch.exe
min_tool=1.3.1
''')
print('bufffix mod ok')

# ---- Mod 15: Fix essence (khảm essence qua RequestEnchant + mở nhiều hộp chọn essence, vá server.jar bằng hook) ----
CD=OUT+'/mods/essfix'; SRC='D:/game/_jf_work/modtool/essfix'
if os.path.exists(CD): shutil.rmtree(CD)
os.makedirs(CD)
for f in ['EssFixPatch.exe','icon.png']: shutil.copy2(SRC+'/'+f, CD+'/'+f)
open(CD+'/mod.ini','w',encoding='utf-8').write('''name=Fix essence
desc=Server: Apply Essence now puts the essence into the equipment slot (it used to fail with "The enchant orb does not match the equipment"), and opening many essence choice boxes at once (e.g. 9) no longer fails. Close the server before Start.
tag=Fix
order=15
version=1.0.3
icon=icon.png
hook=EssFixPatch.exe
min_tool=1.3.1
''')
print('essfix mod ok')
