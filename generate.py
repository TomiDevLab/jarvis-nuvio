#!/usr/bin/env python3
"""Static Stremio/Nuvio addon: Top 10 films/series by country.
Source: JustWatch popularTitles for the country (popularity in that
country). This is NOT Netflix's Top 10 ranking. No account/key needed.
TMDB was not usable: it requires an API key we do not have for this.
"""
import json, urllib.request, pathlib, datetime
ROOT = pathlib.Path(__file__).parent / "top10"
COUNTRIES = {"SK":("Slovensko","sk"),"CZ":("Česko","cs"),"CH":("Švajčiarsko","de"),
 "DE":("Nemecko","de"),"AT":("Rakúsko","de"),"PL":("Poľsko","pl"),
 "HU":("Maďarsko","hu"),"GB":("Veľká Británia","en"),"US":("USA","en")}
GENRES = {"act":"Akčný","ani":"Animovaný","cmy":"Komédia","crm":"Krimi","doc":"Dokumentárny",
 "drm":"Dráma","fml":"Rodinný","fnt":"Fantasy","hrr":"Horor","hst":"Historický",
 "msc":"Hudobný","trl":"Thriller","rma":"Romantický","scf":"Sci-Fi","war":"Vojnový","wsn":"Western","spt":"Športový","rly":"Reality"}
QUERY = """query($country: Country!, $language: Language!, $first: Int!, $filter: TitleFilter) {
 popularTitles(country: $country, first: $first, filter: $filter) { edges { node {
  id objectType
  content(country: $country, language: $language) { title originalReleaseYear posterUrl
    backdrops { backdropUrl } externalIds { imdbId } genres { shortName }
    shortDescription scoring { imdbScore } runtime }
  ... on Show { seasons { content(country: $country, language: $language) { seasonNumber }
    episodes { content(country: $country, language: $language) { episodeNumber title shortDescription } } } }
 } } } }"""
def fetch(country, lang, otype):
    body = json.dumps({"variables":{"country":country,"language":lang,"first":15,
        "filter":{"objectTypes":[otype]}},"query":QUERY}).encode()
    req = urllib.request.Request("https://apis.justwatch.com/graphql", data=body,
        headers={"Content-Type":"application/json","User-Agent":"Mozilla/5.0"})
    with urllib.request.urlopen(req, timeout=30) as r: d = json.load(r)
    return [e["node"] for e in d["data"]["popularTitles"]["edges"]]
def img(url, profile):
    return "https://images.justwatch.com"+url.replace("{profile}",profile).replace("{format}","jpg") if url else None
def meta(node, kind):
    c = node["content"]; imdb = (c.get("externalIds") or {}).get("imdbId")
    if not imdb: return None
    m = {"id":imdb,"type":kind,"name":c["title"],"poster":img(c.get("posterUrl"),"s332"),
     "posterShape":"poster",
     "background":img((c.get("backdrops") or [{}])[0].get("backdropUrl"),"s1920"),
     "description":c.get("shortDescription") or "",
     "releaseInfo":str(c["originalReleaseYear"]) if c.get("originalReleaseYear") else None,
     "imdbRating":(c.get("scoring") or {}).get("imdbScore"),
     "genres":[GENRES.get(g["shortName"],g["shortName"]) for g in c.get("genres") or []],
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
    return {k:v for k,v in m.items() if v is not None}
def write(p,obj):
    p.parent.mkdir(parents=True,exist_ok=True)
    p.write_text(json.dumps(obj,ensure_ascii=False,indent=1))
def manifest(code,name):
    return {"id":f"com.tomidevlab.jarvis.top10.{code.lower()}","version":"1.0.0",
     "name":f"Top 10 {name}",
     "description":f"Top 10 filmov a seriálov podľa popularity v krajine {name} (zdroj JustWatch). Nie je to rebríček Netflixu.",
     "resources":["catalog","meta"],"types":["movie","series"],"idPrefixes":["tt"],
     "catalogs":[{"type":"movie","id":"top10_movies","name":f"Top 10 filmov: {name}"},
                 {"type":"series","id":"top10_series","name":f"Top 10 seriálov: {name}"}],
     "behaviorHints":{"configurable":False}}
summary={}
for code,(name,lang) in COUNTRIES.items():
    base=ROOT/code; write(base/"manifest.json",manifest(code,name)); summary[code]={}
    for kind,otype,cat in (("movie","MOVIE","top10_movies"),("series","SHOW","top10_series")):
        items=[m for m in (meta(n,kind) for n in fetch(code,lang,otype)) if m][:10]
        write(base/"catalog"/kind/f"{cat}.json",
              {"metas":[{k:v for k,v in m.items() if k!="videos"} for m in items]})
        for m in items: write(base/"meta"/kind/f"{m['id']}.json",{"meta":m})
        summary[code][kind]=[m["name"] for m in items]
        print(code,kind,len(items),summary[code][kind][:3])
write(ROOT/"manifest.json",manifest("SK",COUNTRIES["SK"][0]))
write(ROOT/"generated.json",{"generated":datetime.datetime.now(datetime.timezone.utc).isoformat(),
 "source":"JustWatch popularTitles by country; not Netflix ranking","countries":summary})
print("done")
