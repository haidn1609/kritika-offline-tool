# Chuẩn bị thư mục repo GitHub: manifest.json + tool/ModTool.exe + mods/<id>-<ver>.zip
import os,sys,shutil,zipfile,hashlib,json,re,subprocess;sys.stdout.reconfigure(encoding='utf-8')
HERE=os.path.dirname(os.path.abspath(__file__)); REPO=os.path.join(HERE,'repo'); TOOL='D:/game/jifeng/tool'
RAW='https://raw.githubusercontent.com/haidn1609/kritika-offline-tool/main/'
md5=lambda p: hashlib.md5(open(p,'rb').read()).hexdigest()
ver=re.search(r'ToolVersion = "([^"]+)"',open(os.path.join(HERE,'src/ModTool.cs'),encoding='utf-8').read()).group(1)
notes=sys.argv[1] if len(sys.argv)>1 else ''
os.makedirs(REPO+'/tool',exist_ok=True); os.makedirs(REPO+'/mods',exist_ok=True); os.makedirs(REPO+'/src',exist_ok=True)
shutil.copy2(HERE+'/ModTool.exe',REPO+'/tool/ModTool.exe')
for f in ['playbtn/PlayBtnPatch.cs','playbtn/make_icon_playbtn.py','src/ModTool.cs','app.ico','build.sh','package.py','publish.py','build_endb.py','make_icon.py']: shutil.copy2(os.path.join(HERE,f),REPO+'/src/'+os.path.basename(f))
# nguồn mod invfix (để riêng thư mục vì trùng tên build.sh)
for sub,fl in [('invfix',['build.sh','make_icon_invfix.py','src/org/jfzr/modfix/InvFix.java','src/modtool/invfix/Patcher.java']),
               ('petfix',['build.sh','make_icon_petfix.py','src/org/jfzr/modfix/PetFix.java','src/org/jfzr/protocol/PetFixWire.java','src/modtool/petfix/Patcher.java']),
               ('cogwheel',['build.sh','src/org/jfzr/modfix/CogFix.java','src/modtool/cogwheel/Patcher.java']),
               ('classfix',['build.sh','make_icon_classfix.py','src/org/jfzr/modfix/ClassFix.java','src/modtool/classfix/Patcher.java']),
               ('awkfix',['build.sh','make_icon_awkfix.py','src/org/jfzr/data/dao/AwkFix.java','src/modtool/awkfix/Patcher.java']),
               ('towerfix',['build.sh','make_icon_towerfix.py','src/org/jfzr/protocol/TowerFix.java','src/modtool/towerfix/Patcher.java']),
               ('awkpoint',['build.sh','make_icon_awkpoint.py','src/org/jfzr/modfix/AwkPoint.java','src/modtool/awkpoint/Patcher.java']),
               ('impfix',['build.sh','src/org/jfzr/feature/ImpFix.java','src/modtool/impfix/Patcher.java']),
               ('questfix',['build.sh','make_icon_questfix.py','src/org/jfzr/modfix/QuestFix.java','src/modtool/questfix/Patcher.java']),
               ('cardfix',['build.sh','src/org/jfzr/data/dao/CardFix.java','src/modtool/cardfix/Patcher.java']),
               ('trainfix',['build.sh','src/org/jfzr/modfix/TrainFix.java','src/modtool/trainfix/Patcher.java']),
               ('essfix',['build.sh','src/org/jfzr/data/dao/EssFix.java','src/modtool/essfix/Patcher.java']),
               ('jarhook',['build_hook.sh','HookRunner.cs','src/modtool/jarhook/JarHook.java'])]:
    for f in fl:
        dst=REPO+'/src/'+sub+'/'+f; os.makedirs(os.path.dirname(dst),exist_ok=True); shutil.copy2(HERE+'/'+sub+'/'+f,dst)
old=REPO+'/src/invfix/InvFixPatch.cs'
if os.path.exists(old): os.remove(old)   # đã thay bằng jarhook/HookRunner.cs
mods=[]
for mid in sorted(os.listdir(TOOL+'/mods')):
    d=TOOL+'/mods/'+mid
    if mid.startswith('.') or not os.path.isfile(d+'/mod.ini'): continue
    ini=dict(l.split('=',1) for l in open(d+'/mod.ini',encoding='utf-8').read().splitlines() if '=' in l)
    mv=ini.get('version','1.0.0'); zp=f'{REPO}/mods/{mid}-{mv}.zip'
    if not os.path.exists(zp):
        for old in os.listdir(REPO+'/mods'):
            if old.startswith(mid+'-') and old.endswith('.zip'): os.remove(REPO+'/mods/'+old)
        with zipfile.ZipFile(zp,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
            for root,_,fs in os.walk(d):
                for f in fs:
                    full=os.path.join(root,f); z.write(full,os.path.relpath(full,d).replace('\\','/'))
    icon=ini.get('icon','')
    if icon: shutil.copy2(d+'/'+icon,f'{REPO}/mods/{mid}.png')
    mods.append({'id':mid,'name':ini.get('name',mid),'desc':ini.get('desc',''),'tag':ini.get('tag','Mod'),'order':int(ini.get('order','100')),
                 'version':mv,'min_tool':ini.get('min_tool',''),'url':RAW+f'mods/{mid}-{mv}.zip','md5':md5(zp),'size':os.path.getsize(zp),'icon':RAW+f'mods/{mid}.png' if icon else ''})
# removed.txt: mỗi dòng 1 id mod đã ngừng phát hành -> tool sẽ gỡ khỏi game và xoá
rem=[l.strip() for l in open(HERE+'/removed.txt',encoding='utf-8')] if os.path.exists(HERE+'/removed.txt') else []
shutil.copy2(TOOL+'/README.txt',REPO+'/tool/README.txt')
man={'tool':{'version':ver,'url':RAW+'tool/ModTool.exe','md5':md5(REPO+'/tool/ModTool.exe'),'notes':notes},'mods':mods,'removed':[x for x in rem if x],
     'files':[{'path':'README.txt','url':RAW+'tool/README.txt','md5':md5(REPO+'/tool/README.txt')}]}
json.dump(man,open(REPO+'/manifest.json','w',encoding='utf-8'),ensure_ascii=False,indent=2)
open(REPO+'/README.md','w',encoding='utf-8').write(f'''# Kritika Offline Mod Tool

Mod tool for the **jifeng** Kritika offline package.

## Download
Download **[ModTool.exe]({RAW}tool/ModTool.exe)** (Windows 10/11) and run it — mods are downloaded automatically.

1. Close the game, launcher (`启动器.exe`) and server.
2. Run `ModTool.exe`, choose your game folder (the folder containing `bin32` and `Resource`, e.g. `D:\\game\\jifeng`).
3. Turn on the mods you want and click **Start** to apply them, then open the game with the launcher.
4. **Roll Back** restores the original files (backups are kept in `<game folder>\\.modtool`).

The tool checks this repository on start-up (`manifest.json`) and offers to install new tool versions, new/updated mods and fixes, and removes discontinued mods.

## Publishing an update (maintainer)
1. Edit the mod in `tool/mods/<id>` and raise `version=` in its `mod.ini` (or raise `ToolVersion` in `src/ModTool.cs` and rebuild).
2. To discontinue a mod, add its id to `removed.txt`.
3. Run `python publish.py "release notes"`, then commit and push.

## Mods
''' + ''.join(f"- **{m['name']}** v{m['version']} — {m['desc']}\n" for m in mods) + f'''
Current tool version: **v{ver}**
''')
print(json.dumps(man,ensure_ascii=False,indent=1)[:1500])
