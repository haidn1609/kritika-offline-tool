# Tạo en.db cho mod EngSub: text_en + name_map (tên shop zh->en)
import sys,sqlite3,os,re;sys.stdout.reconfigure(encoding='utf-8')
sys.path.insert(0,'D:/game/_jf_work')
out=sys.argv[1]
if os.path.exists(out): os.remove(out)
src=sqlite3.connect('file:D:/game/jifeng/bin32/ser/data/jfzr.db?mode=ro',uri=True)
d=sqlite3.connect(out)
d.execute("CREATE TABLE text_en(key TEXT PRIMARY KEY, en TEXT NOT NULL) WITHOUT ROWID")
d.executemany("INSERT INTO text_en VALUES(?,?)",src.execute("select key,en from text_en"))
d.execute("CREATE TABLE name_map(zh TEXT PRIMARY KEY, en TEXT NOT NULL) WITHOUT ROWID")
pairs=set()
for q in ["select b.product_name,p.product_name from bak_direct_purchase_product b join direct_purchase_product p on p.oid_product=b.oid_product",
          "select b.name,g.name from bak_gift_window_package b join gift_window_package g on g.window=b.window and g.pkg=b.pkg",
          "select b.memo,g.memo from bak_gift_window_package b join gift_window_package g on g.window=b.window and g.pkg=b.pkg",
          "select b.title,l.title from bak_login_channel b join login_channel l on l.id=b.id"]:
    for a,b in src.execute(q):
        if a and b and a!=b: pairs.add((a,b))
d.executemany("INSERT OR REPLACE INTO name_map VALUES(?,?)",pairs)
d.commit(); d.execute("VACUUM"); d.close()
print(len(pairs), os.path.getsize(out))
