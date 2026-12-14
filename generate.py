#!/usr/bin/env python3
"""Static Stremio/Nuvio catalog addon (Netflix-like rows) by country.
Source: JustWatch popularTitles for the country. NOT Netflix ranking/data.
CZ/SK dubbing/subtitles and 4K/HDR are not provided by this source, so no
such catalog is faked; the manifest description says so.
SK/CH get all catalogs; other countries keep Top 10 only.
"""
import json, urllib.request, urllib.error, pathlib, datetime, time, re
ROOT = pathlib.Path(__file__).parent / "top10"
COUNTRIES = {"SK":("Slovensko","sk"),"CZ":("Česko","cs"),"CH":("Švajčiarsko","de"),
 "DE":("Nemecko","de"),"AT":("Rakúsko","de"),"PL":("Poľsko","pl"),
 "HU":("Maďarsko","hu"),"GB":("Veľká Británia","en"),"US":("USA","en")}
FULL = {"SK","CH"}
GENRES = {"act":"Akčný","ani":"Animovaný","cmy":"Komédia","crm":"Krimi","doc":"Dokumentárny",
 "drm":"Dráma","fml":"Rodinný","fnt":"Fantasy","hrr":"Horor","hst":"Historický",
 "msc":"Hudobný","trl":"Thriller","rma":"Romantický","scf":"Sci-Fi","war":"Vojnový",
 "wsn":"Western","spt":"Športový","rly":"Reality","eur":"Európsky"}
QUERY = """query($country: Country!, $language: Language!, $first: Int!, $filter: TitleFilter) {
 popularTitles(country: $country, first: $first, filter: $filter) { edges { node {
  id objectType
  content(country: $country, language: $language) { title originalReleaseYear posterUrl
    backdrops { backdropUrl } externalIds { imdbId } genres { shortName }
    shortDescription scoring { imdbScore } runtime }
  ... on Show { seasons { content(country: $country, language: $language) { seasonNumber }
    episodes { content(country: $country, language: $language) { episodeNumber title shortDescription } } } }
 } } } }"""
YEAR = datetime.date.today().year
def fetch(country, lang, otype, extra=None, first=40):
    filt = {"objectTypes":[otype]}; filt.update(extra or {})
    body = json.dumps({"variables":{"country":country,"language":lang,"first":first,
        "filter":filt},"query":QUERY}).encode()
    for attempt in range(4):
        try:
            req = urllib.request.Request("https://apis.justwatch.com/graphql", data=body,
                headers={"Content-Type":"application/json","User-Agent":"Mozilla/5.0"})
            with urllib.request.urlopen(req, timeout=30) as r: d = json.load(r)
            if not d.get("data"):
                print("graphql error",country,otype,extra,str(d)[:200],flush=True)
                return []
            return [e["node"] for e in d["data"]["popularTitles"]["edges"]]
        except Exception:
            if attempt == 3: raise
            time.sleep(3*(attempt+1))
def img(url, profile):
    return "https://images.justwatch.com"+url.replace("{profile}",profile).replace("{format}","jpg") if url else None
def meta(node, kind):
    c = node["content"]; imdb = (c.get("externalIds") or {}).get("imdbId")
    if not imdb or not c.get("posterUrl"): return None
    m = {"id":imdb,"type":kind,"name":c["title"],"poster":img(c.get("posterUrl"),"s332"),
     "posterShape":"poster",
     "background":img((c.get("backdrops") or [{}])[0].get("backdropUrl"),"s1920"),
     "description":c.get("shortDescription") or "",
     "releaseInfo":str(c["originalReleaseYear"]) if c.get("originalReleaseYear") else None,
     "imdbRating":(c.get("scoring") or {}).get("imdbScore"),
     "genres":[GENRES.get(g["shortName"],g["shortName"]) for g in c.get("genres") or []],
     "_g":[g["shortName"] for g in c.get("genres") or []],
     "_year":c.get("originalReleaseYear"), "_runtime":c.get("runtime"),
     "runtime":f"{c['runtime']} min" if c.get("runtime") else None}
    if kind=="series":
        videos=[]
        for s in node.get("seasons") or []:
            sn=(s.get("content") or {}).get("seasonNumber")
            if not sn: continue
            for e in s.get("episodes") or []:
                ec=e.get("content") or {}
                if not ec.get("episodeNumber"): continue
                videos.append({"id":f"{imdb}:{sn}:{ec['episodeNumber']}",
                  "title":ec.get("title") or f"Epizóda {ec['episodeNumber']}",
                  "season":sn,"episode":ec["episodeNumber"],
                  "overview":ec.get("shortDescription") or ""})
        m["videos"]=videos
    return m
def clean(m):
    return {k:v for k,v in m.items() if v is not None and not k.startswith("_")}
def write(p,obj):
    p.parent.mkdir(parents=True,exist_ok=True)
    p.write_text(json.dumps(obj,ensure_ascii=False,indent=1))
XMAS = re.compile(r"viano|christmas|santa|grinch|polárny expres|sám doma|home alone|weihnacht|noël|elf", re.I)
# (id, name, fetch-filter, postfilter-key, limit)
def catalog_defs(kind):
    noun = "filmov" if kind=="movie" else "seriálov"
    defs = [
     # Čo pozerať dnes večer: balanced pick + mood / company / time rows.
     # CZ/SK dubbing/subtitles are not in this source; in Nuvio Jarvis the
     # stream is auto-selected CZ/SK in best quality when playback starts.
     ("dnes_vecer", "Čo pozerať dnes večer", {}, "evening", 30),
     ("vecer_oddych", "Dnes večer: oddych a smiech", {"genres":["cmy"]}, "mood", 30),
     ("vecer_napatie", "Dnes večer: napätie", {"genres":["trl"]}, "mood", 30),
     ("vecer_romantika", "Dnes večer: romantika vo dvojici", {"genres":["rma"]}, "mood", 30),
     ("vecer_rodina", "Dnes večer: s rodinou a deťmi", {"genres":["fml"]}, "mood", 30),
     ("trendy", "Trendy teraz", {}, None, 30),
     ("nove_vydania", "Nové vydania", {"releaseYear":{"min":YEAR-1,"max":YEAR}}, None, 30),
     (f"top10_{noun}", f"Top 10 {noun}", {}, None, 10),
     (f"najnovsie_{noun}", f"Najnovšie {noun}", {"releaseYear":{"min":YEAR,"max":YEAR}}, None, 30),
     ("akcne","Akčné",{"genres":["act"]},None,30),
     ("komedie","Komédie",{"genres":["cmy"]},None,30),
     ("dramy","Drámy",{"genres":["drm"]},None,30),
     ("horory","Horory",{"genres":["hrr"]},None,30),
     ("romanticke","Romantické",{"genres":["rma"]},None,30),
     ("dokumenty","Dokumenty",{"genres":["doc"]},None,30),
     ("ocenene","Ocenené",{},"rated",30),
     ("detske_rodinne","Detské a rodinné",{"genres":["fml"]},None,30),
     ("anime","Anime",{"genres":["ani"]},None,30),
     ("medzinarodne","Medzinárodné",{"genres":["eur"]},None,30),
     ("vianocne","Vianočné",{"genres":["fml"]},"xmas",30),
     ("rozpravky","Rozprávky",{"genres":["ani","fml"]},None,30),
    ]
    if kind=="movie":
        defs.insert(5, ("vecer_kratke","Dnes večer: krátke do 100 minút",
                        {"runtime":{"max":100}},"mood",30))
        defs.insert(6, ("vecer_dlhy","Dnes večer: dlhý film",
                        {"runtime":{"min":130}},"mood",30))
        defs.append(("kratke","Krátke filmy na jeden večer",{"runtime":{"max":95}},None,30))
    else:
        defs=[d for d in defs if d[0]!="vianocne"]
    return defs
def manifest(code,name,full):
    cats=[]
    for kind in ("movie","series"):
        for cid,cname,_,_,_ in (catalog_defs(kind) if full else
                [(f"top10_{'filmov' if kind=='movie' else 'seriálov'}",
                  f"Top 10 {'filmov' if kind=='movie' else 'seriálov'}",{},None,10)]):
            label = cname if not cid.startswith("top10") else f"{cname}: {name}"
            cats.append({"type":kind,"id":cid,"name":label})
    return {"id":f"com.tomidevlab.jarvis.catalogs.{code.lower()}","version":"2.1.0",
     "name":f"Katalógy {name}" if full else f"Top 10 {name}",
     "description":(f"Netflix-štýl katalógy podľa popularity v krajine {name} (zdroj JustWatch): "
       "Čo pozerať dnes večer (nálada, spoločnosť, krátke/dlhý film), trendy, nové vydania, "
       "Top 10, žánre, detské, anime, vianočné a ďalšie. "
       "Nie je to Netflix ani jeho rebríček. Zdroj neposkytuje CZ/SK dabing/titulky ani 4K/HDR; "
       "v Nuvio Jarvis sa stream pri prehrávaní vyberie sám CZ/SK v najlepšej kvalite."),
     "resources":["catalog","meta"],"types":["movie","series"],"idPrefixes":["tt"],
     "catalogs":cats,"behaviorHints":{"configurable":False}}
summary={}
for code,(name,lang) in COUNTRIES.items():
    full = code in FULL
    base=ROOT/code; write(base/"manifest.json",manifest(code,name,full)); summary[code]={}
    seen_meta=set()
    for kind,otype in (("movie","MOVIE"),("series","SHOW")):
        defs = catalog_defs(kind) if full else \
            [d for d in catalog_defs(kind) if d[0].startswith("top10")]
        # trendy pool reused for top10/ocenene to save requests
        pool=None
        for cid,cname,filt,post,limit in defs:
            if cid.startswith("top10") and pool is not None:
                items=pool[:10]
            elif post=="rated" and pool is not None:
                items=sorted([m for m in pool if (m.get("imdbRating") or 0)>=7.5],
                             key=lambda m:-m["imdbRating"])[:limit]
                if len(items)<10:  # widen pool
                    extra=[m for m in (meta(n,kind) for n in fetch(code,lang,otype,{},15)) if m]
                    pool=extra
                    items=sorted([m for m in pool if (m.get("imdbRating") or 0)>=7.5],
                                 key=lambda m:-m["imdbRating"])[:limit]
            else:
                nodes=fetch(code,lang,otype,filt,15)
                items=[m for m in (meta(n,kind) for n in nodes) if m]
                if post=="xmas":
                    items=[m for m in items if XMAS.search(m["name"]+" "+m["description"])]
                elif post in ("evening","mood"):
                    # Tonight pick: popular in the country, decent rating;
                    # a movie for one evening should not run all night.
                    good=[m for m in items if (m.get("imdbRating") or 0)>=6.8]
                    if post=="evening" and kind=="movie":
                        fit=[m for m in good if not m.get("_runtime")
                             or 70<=m["_runtime"]<=155]
                        if len(fit)>=10: good=fit
                    if len(good)>=10: items=good
                    # Popularity order with a rating boost, so an obscure
                    # 9.3 documentary does not outrank tonight's big title.
                    items=[m for _,m in sorted(enumerate(items),
                        key=lambda p:-((p[1].get("imdbRating") or 0)-p[0]*0.04))]
                items=items[:limit]
                if cid=="trendy": pool=items
            # dedupe keep order
            uniq=[]; ids=set()
            for m in items:
                if m["id"] not in ids: ids.add(m["id"]); uniq.append(m)
            items=uniq
            payload={"metas":[{k:v for k,v in clean(m).items() if k!="videos"} for m in items]}
            write(base/"catalog"/kind/f"{cid}.json",payload)
            if cid.startswith("top10"):  # backward compat with v1 ids
                write(base/"catalog"/kind/f"top10_{'movies' if kind=='movie' else 'series'}.json",payload)
            for m in items:
                if (kind,m["id"]) not in seen_meta:
                    seen_meta.add((kind,m["id"]))
                    write(base/"meta"/kind/f"{m['id']}.json",{"meta":clean(m)})
            summary[code][f"{kind}/{cid}"]=len(items)
            print(code,kind,cid,len(items),flush=True)
            time.sleep(0.4)
write(ROOT/"manifest.json",manifest("SK",COUNTRIES["SK"][0],True))
write(ROOT/"generated.json",{"generated":datetime.datetime.now(datetime.timezone.utc).isoformat(),
 "source":"JustWatch popularTitles by country; not Netflix ranking; no CZ/SK dubbing/subtitles or 4K/HDR in source",
 "countries":summary})
print("done")
