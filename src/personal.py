"""Conservative promotion experiment for synthetic entries. No connection to a system IME."""
import sqlite3

class LearningStore:
    def __init__(self,path):
        self.db=sqlite3.connect(path)
        self.db.execute("""CREATE TABLE IF NOT EXISTS evidence
            (context TEXT, surface TEXT, day INTEGER, PRIMARY KEY(context,surface,day))""")
    def observe(self,context,surface,day,*,source="manual",stable=True,private=False):
        if private or not stable or source!="manual":return
        if not surface or len(surface.split())>4 or len(context.split())>2:return
        with self.db:
            self.db.execute("INSERT OR IGNORE INTO evidence VALUES(?,?,?)",(context,surface,day))
    def suggest(self,context,private=False):
        if private:return []
        return [r[0] for r in self.db.execute("""SELECT surface FROM evidence WHERE context=?
            GROUP BY surface HAVING count(*)>=3 ORDER BY count(*) DESC,max(day) DESC,surface LIMIT 3""",(context,))]
    def remove(self,surface):
        with self.db:
            for ctx,value in self.db.execute("SELECT DISTINCT context,surface FROM evidence").fetchall():
                if value==surface or ctx==surface or surface in ctx.split() or surface in value.split():
                    self.db.execute("DELETE FROM evidence WHERE context=? AND surface=?",(ctx,value))
    def inspect(self):
        return list(self.db.execute("SELECT context,surface,count(*),max(day) FROM evidence GROUP BY context,surface ORDER BY context,surface"))
    def edit(self,context,old,new):
        if old==new:return
        with self.db:
            self.db.execute("INSERT OR IGNORE INTO evidence SELECT context,?,day FROM evidence WHERE context=? AND surface=?",(new,context,old))
            self.db.execute("DELETE FROM evidence WHERE context=? AND surface=?",(context,old))
    def reset(self):
        with self.db:self.db.execute("DELETE FROM evidence")
    def close(self):
        self.db.close()

