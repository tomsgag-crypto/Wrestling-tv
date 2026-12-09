"""New film trailers from Rotten Tomatoes Trailers on YouTube, for Free TV's "trailers before the film".
Each trailer is matched to its film on TMDB for genres, release date and UK age rating.
Rotten Tomatoes' own uploads carry YouTube adverts, so each film's trailer is swapped for the studio's official upload
(from TMDB's video list) where there is one; studios rarely put adverts on their own trailers.
Adds "rtt" to the listings file: [[videoId, film title, [genre ids], release date, age rating, tmdb id, RT videoId], ...] newest first."""
import json, os, re, sys, urllib.parse, urllib.request, datetime

YT = os.environ.get("YT_API_KEY", "")
TM = os.environ.get("TMDB_KEY", "")
path = sys.argv[1]
data = json.load(open(path))
old = {x[6]: x for x in data.get("rtt", []) if isinstance(x, list) and len(x) >= 7}   # matched before (keyed by the RT upload): kept
AGGREGATORS = re.compile(r"rotten tomatoes|fandango|movieclips|kinocheck|filmselect|joblo|ign|screen rant|movie coverage|trailer ?(hub|central)|zero media|flicks|cineplex|odeon|vue|imdb", re.I)

def get(url):
    return json.loads(urllib.request.urlopen(url, timeout=60).read())
def yt(ep, **q):
    q["key"] = YT
    return get("https://www.googleapis.com/youtube/v3/" + ep + "?" + urllib.parse.urlencode(q))
def tmdb(ep, **q):
    q["api_key"] = TM
    return get("https://api.themoviedb.org/3" + ep + "?" + urllib.parse.urlencode(q))

def channel():
    for h in ("@RottenTomatoesTRAILERS", "@rottentomatoestrailers"):
        try:
            it = yt("channels", part="contentDetails,snippet", forHandle=h).get("items", [])
            if it: return it[0]
        except Exception as e: print(h, e)
    ids = [i["snippet"]["channelId"] for i in yt("search", part="snippet", q="Rotten Tomatoes Trailers", type="channel", maxResults=5).get("items", [])]
    for c in yt("channels", part="contentDetails,snippet", id=",".join(ids)).get("items", []) if ids else []:
        if "trailer" in c["snippet"]["title"].lower(): return c
    return None

# "Avatar: Fire and Ash Final Trailer (2025)" → ("Avatar: Fire and Ash", 2025); TV series and clips are skipped
def parse(t):
    if re.search(r"\b(season|series|episode|clip|featurette|behind the scenes|interview|review|recap|tv spot|exclusive clip|first look)\b", t, re.I): return None
    m = re.match(r"^(.*?)\s+(?:official\s+|final\s+|new\s+|international\s+|teaser\s+|red band\s+|uk\s+|us\s+)*(?:teaser\s+)?trailer\b.*?(?:\((\d{4})\))?\s*$", t, re.I)
    if not m: return None
    name = re.sub(r"\s*[|–-]\s*$", "", m.group(1)).strip(" -|")
    yr = m.group(2) or (re.search(r"\((\d{4})\)", t) or [None, None])[1]
    return (name, int(yr) if yr else None) if name else None

# the studio's own trailer for a TMDB film: official YouTube trailers first, newest first
def studio(tm):
    try: vs = tmdb("/movie/%d/videos" % tm, language="en-US").get("results", [])
    except Exception: return []
    vs = [v for v in vs if v.get("site") == "YouTube" and v.get("type") in ("Trailer", "Teaser") and v.get("key")]
    vs.sort(key=lambda v: (not v.get("official"), v.get("type") != "Trailer", -(int(re.sub(r"\D", "", v.get("published_at") or "0")[:8] or 0))))
    return [v["key"] for v in vs[:6]]

def cert(tm):
    try:
        for x in tmdb("/movie/%d/release_dates" % tm).get("results", []):
            if x.get("iso_3166_1") == "GB":
                for r in x.get("release_dates", []):
                    if r.get("certification"): return r["certification"]
    except Exception: pass
    return ""

out = []
try:
    if not (YT and TM): raise RuntimeError("needs YT_API_KEY and TMDB_KEY")
    c = channel()
    if not c: raise RuntimeError("Rotten Tomatoes Trailers not found")
    print("channel:", c["snippet"]["title"], c["id"])
    up, tok, vids = c["contentDetails"]["relatedPlaylists"]["uploads"], None, []
    for _ in range(4):   # the latest 200 uploads
        j = yt("playlistItems", part="snippet,contentDetails", playlistId=up, maxResults=50, **({"pageToken": tok} if tok else {}))
        vids += [(i["contentDetails"]["videoId"], i["snippet"]["title"], i["contentDetails"].get("videoPublishedAt", "")) for i in j.get("items", [])]
        tok = j.get("nextPageToken")
        if not tok: break
    # only trailers that can be played inside Free TV (embeddable, not blocked in the UK)
    ok = {}
    for b in range(0, len(vids), 50):
        for v in yt("videos", part="status,contentDetails", id=",".join(x[0] for x in vids[b:b + 50])).get("items", []):
            rr = v["contentDetails"].get("regionRestriction") or {}
            if v["status"].get("embeddable") and "GB" not in rr.get("blocked", []) and (not rr.get("allowed") or "GB" in rr["allowed"]): ok[v["id"]] = 1
    today = datetime.date.today().isoformat()
    for vid, title, pub in vids:
        if vid not in ok: continue
        if vid in old: out.append(old[vid]); continue
        p = parse(title)
        if not p: continue
        try:
            q = {"query": p[0], "include_adult": "false"}
            if p[1]: q["year"] = p[1]
            r = tmdb("/search/movie", **q).get("results", []) or tmdb("/search/movie", query=p[0]).get("results", [])
        except Exception: r = []
        r = [x for x in r if (x.get("release_date") or "9999") >= (datetime.date.today() - datetime.timedelta(days=400)).isoformat()]
        if not r: continue
        f = r[0]
        out.append([vid, f.get("title") or p[0], f.get("genre_ids") or [], f.get("release_date") or "", cert(f["id"]), f["id"], vid, studio(f["id"])])
    # swap in the studio upload: must be embeddable in the UK and not from a trailer-aggregator channel
    cand = sorted({k for x in out if len(x) > 7 for k in x[7]})
    good = {}
    for b in range(0, len(cand), 50):
        try:
            for v in yt("videos", part="status,contentDetails,snippet", id=",".join(cand[b:b + 50])).get("items", []):
                rr = v["contentDetails"].get("regionRestriction") or {}
                if v["status"].get("embeddable") and "GB" not in rr.get("blocked", []) and (not rr.get("allowed") or "GB" in rr["allowed"]) \
                   and not AGGREGATORS.search(v["snippet"].get("channelTitle", "")): good[v["id"]] = v["snippet"].get("channelTitle", "")
        except Exception as e: print("studio check:", e)
    swapped, seen, final = 0, set(), []
    for x in out:
        if len(x) > 7:
            pick = next((k for k in x[7] if k in good), None)
            if pick: x[0] = pick; swapped += 1
            x = x[:7]
        elif x[0] != x[6]: swapped += 1
        if x[0] in seen or x[5] in seen: continue
        seen.add(x[0]); seen.add(x[5]); final.append(x)
    out = final
    print(len(vids), "uploads,", len(ok), "playable,", len(out), "film trailers matched,", swapped, "using the studio's own upload (no RT adverts)")
    for x in out[:8]: print("  ", x[1], x[3], x[4], x[2])
    if len(out) >= 10: data["rtt"] = out
except Exception as e:
    print("trailers failed:", e)
json.dump(data, open(path, "w"))
