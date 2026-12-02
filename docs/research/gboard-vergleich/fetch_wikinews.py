"""Fetch random Wikinews articles (DE/EN) with page and revision ids.

The raw dump stays local (it is only the input of gen_set.py). The frozen test set
that gen_set.py writes records page id, revision id and title of every sentence,
so the selection is traceable. Wikinews text is CC BY 2.5.

usage: python fetch_wikinews.py out.json [articles_per_language]
"""
import json, sys, time, urllib.parse, urllib.request

UA = "satz-gboard-compare/1.0 (offline keyboard research script)"

def get(lang, params):
    url = f"https://{lang}.wikinews.org/w/api.php?" + urllib.parse.urlencode(params)
    for attempt in range(6):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=30) as r:
                return json.load(r)
        except urllib.error.HTTPError as e:
            if e.code != 429: raise
            time.sleep(10 * (attempt + 1))
    raise RuntimeError("rate limited")

def main():
    out = sys.argv[1]; n = int(sys.argv[2]) if len(sys.argv) > 2 else 150
    data = {}
    for lang in ("de", "en"):
        pages = {}
        ids = []
        while len(ids) < n:
            q = get(lang, {"action": "query", "list": "random", "rnnamespace": 0, "rnlimit": 20, "format": "json"})
            ids += [r["id"] for r in q["query"]["random"] if r["id"] not in ids]
            time.sleep(1.5)
        for i in range(0, n, 20):
            batch = ids[i:i + 20]
            # Wikinews articles carry their whole body before the first heading ("Sources"), so the intro is the text.
            q = get(lang, {"action": "query", "pageids": "|".join(map(str, batch)), "prop": "extracts|revisions",
                           "rvprop": "ids", "exintro": 1, "explaintext": 1, "exlimit": 20, "format": "json"})
            for p in q["query"]["pages"].values():
                if p.get("extract") and p.get("revisions"):
                    pages[p["pageid"]] = {"pageid": p["pageid"], "revid": p["revisions"][0]["revid"], "title": p["title"], "extract": p["extract"]}
            time.sleep(1.5)
        data[lang] = sorted(pages.values(), key=lambda p: p["pageid"])
        print(lang, len(pages), file=sys.stderr)
    json.dump(data, open(out, "w", encoding="utf-8"), ensure_ascii=False)

if __name__ == "__main__":
    main()
