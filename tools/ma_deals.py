"""$5 Movies app: every film on Movies Anywhere that is $5 or under at either shop, with the
Google Play/YouTube and Fandango prices shown on its page, plus genre and release date from TMDB."""
import asyncio, datetime, json, os, re, sys, urllib.parse, urllib.request
from playwright.async_api import async_playwright

SITE = "https://moviesanywhere.com"
TM = os.environ.get("TMDB_KEY", "")
OUT = sys.argv[1]
LIMIT = int(os.environ.get("LIMIT") or 0)

def get(u):
    return json.loads(urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "Mozilla/5.0"}), timeout=60).read())

def iso(d):
    m = re.match(r"(\d{4})-(\d\d?)-(\d\d?)", str(d or ""))
    return "%s-%02d-%02d" % (m.group(1), int(m.group(2)), int(m.group(3))) if m else ""

async def light(route):
    r = route.request
    if r.resource_type in ("image", "media", "font") or not re.search(r"moviesanywhere\.com", r.url.split("?")[0]):
        await route.abort()
    else:
        await route.continue_()

async def links(ctx):
    page = await ctx.new_page()
    await page.goto(SITE + "/collection/under-5", timeout=90000)
    await page.wait_for_selector('a[href*="/movie/"]', timeout=60000)
    seen, same = {}, 0
    for _ in range(600):   # the list grows as you scroll
        before = len(seen)
        for h in await page.eval_on_selector_all('a[href*="/movie/"]', "a => a.map(x => x.getAttribute('href'))"):
            seen[h] = 1
        same = same + 1 if len(seen) == before else 0
        if same > 20: break
        await page.mouse.wheel(0, 3000)
        await page.wait_for_timeout(700)
    await page.close()
    return list(seen)

def every_film():
    xml = urllib.request.urlopen(urllib.request.Request(SITE + "/sitemap-movies.xml", headers={"User-Agent": "Mozilla/5.0"}), timeout=90).read().decode()
    return re.findall(r"<loc>%s(/movie/[^<]+)</loc>" % re.escape(SITE), xml)

async def film(page, path, replies):
    await page.goto(SITE + path, timeout=60000)
    ld = page.locator('script[type="application/ld+json"]').first
    info = json.loads(await ld.text_content(timeout=20000))
    # the price button says "From $x" (the cheapest shop) or, on many films, just "See Retailers"
    button = page.get_by_role("button", name=re.compile(r"^(From \$|See Retailers)"))
    try:
        await button.first.wait_for(timeout=8000)
    except Exception:
        button = None   # not on sale anywhere
    prices = {}
    replies.clear()
    if button:
        label = await button.first.get_attribute("aria-label") or await button.first.inner_text()
        low = re.search(r"\$(\d+\.\d\d)", label)
        if not low or float(low.group(1)) <= 5:
            await button.first.click(timeout=20000)
            await page.wait_for_selector('li[role="button"]', timeout=20000)
            try:
                await page.wait_for_selector('li[role="button"]:has-text("$")', timeout=5000)
            except Exception:
                pass
            for row in await page.locator('li[role="button"]').all_inner_texts():
                m = re.search(r"\$(\d+\.\d\d)", row)
                if not m: continue
                if row.startswith("Google Play"): prices["google"] = float(m.group(1))
                elif row.startswith("Fandango"): prices["fandango"] = float(m.group(1))
            # the Fandango "buy" link carries the film's id, which opens its page on Fandango's website
            for r in replies:
                try: text = await r.text()
                except Exception: continue
                m = re.search(r"retailer(?:=|\\u003d)VUD(?:&|\\u0026)id(?:=|\\u003d)([0-9A-Za-z./-]+)", text)
                if m: prices["fandangoUrl"] = "https://athome.fandango.com/movies/?keyChestEditionUmid=" + m.group(1)
    return {"path": path, "url": SITE + path, "title": re.sub(r"\s*\((19|20)\d\d\)$", "", info.get("name", "")),
            "year": str(info.get("dateCreated") or "")[:4], "date": iso(info.get("datePublished")),
            "poster": info.get("image", "") + "?w=200", **prices}

async def worker(ctx, queue, done, failed):
    page = await ctx.new_page()
    replies = []
    page.on("response", lambda r: replies.append(r) if "graphql" in r.url else None)
    while queue:
        path = queue.pop()
        for attempt in range(2):
            try:
                done.append(await film(page, path, replies))
                break
            except Exception as e:
                if attempt: failed.append(path); print("failed", path, str(e).splitlines()[0])
        if (len(done) + len(failed)) % 500 == 0: print(len(done), "read,", len(failed), "failed,", len(queue), "to go", flush=True)
    await page.close()

def imdb(f, old, ratings):
    tt = (old.get(f["path"]) or {}).get("imdb")
    if not tt and f.get("tmdb"):
        try: tt = get("https://api.themoviedb.org/3/movie/%d/external_ids?api_key=%s" % (f["tmdb"], TM)).get("imdb_id")
        except Exception: pass
    if tt:
        f["imdb"] = tt
        if tt[2:] in ratings: f["rating"] = ratings[tt[2:]] / 10

def details(f, old, genres):
    o = old.get(f["path"])
    if o and o.get("tmdb"):
        f.update(tmdb=o["tmdb"], genres=o["genres"], date=o["date"])
        return
    f.update(tmdb=0, genres=[])
    norm = lambda t: re.sub(r"[^a-z0-9]", "", (t or "").lower())
    try:
        res = get("https://api.themoviedb.org/3/search/movie?" + urllib.parse.urlencode({"api_key": TM, "query": f["title"]}))["results"]
    except Exception as e:
        print("tmdb failed", f["title"], type(e).__name__); return
    def rank(r):
        y = (r.get("release_date") or "")[:4]
        gap = abs(int(y) - int(f["year"])) if y and f["year"].isdigit() else 9
        return (norm(r.get("title")) != norm(f["title"]), gap > 1, -(r.get("popularity") or 0))
    if res:
        b = min(res, key=rank)
        f.update(tmdb=b["id"], genres=[genres[i] for i in b.get("genre_ids", []) if i in genres], date=b.get("release_date") or f["date"])

async def main():
    async with async_playwright() as p:
        browser = await p.chromium.launch()
        ctx = await browser.new_context(locale="en-US")
        await ctx.route("**/*", light)
        # Movies Anywhere's own "$5 and under" page misses films, so read every film on the site
        section = await links(ctx)
        paths = list(dict.fromkeys(section + every_film()))
        print("films in the $5 section:", len(section), "on the whole site:", len(paths), flush=True)
        if LIMIT: paths = paths[:LIMIT]
        queue, done, failed = list(paths), [], []
        await asyncio.gather(*[worker(ctx, queue, done, failed) for _ in range(6)])
        await browser.close()
    # never replace a good list with a broken one
    if not paths or len(done) < 0.8 * len(paths) or (not LIMIT and len(paths) < 5000):
        sys.exit("only %d of %d films could be read: not publishing" % (len(done), len(paths)))
    films = [f for f in done if min(f.get("google", 99), f.get("fandango", 99)) <= 5]
    old = {}
    try:
        old = {f["path"]: f for f in get("https://github.com/tomsgag-crypto/Wrestling-tv/releases/download/ma-deals/ma-deals.json")["films"]}
    except Exception: pass
    genres = {g["id"]: g["name"] for g in get("https://api.themoviedb.org/3/genre/movie/list?api_key=" + TM)["genres"]} if TM else {}
    try: ratings = get("https://github.com/tomsgag-crypto/Wrestling-tv/releases/download/imdb-ratings/imdb.json")
    except Exception: ratings = {}
    for f in films:
        if TM: details(f, old, genres)
        else: f.update(tmdb=0, genres=[])
        imdb(f, old, ratings)
    json.dump({"updated": datetime.date.today().strftime("%-d %b %Y"), "films": films}, open(OUT, "w"), separators=(",", ":"))
    print("published", len(films), "of", len(done), "read;", len(failed), "failed")

asyncio.run(main())
