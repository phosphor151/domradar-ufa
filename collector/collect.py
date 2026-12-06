"""
Сборщик данных для «ДомРадар Уфа».

Источники (оба разрешают обход в robots.txt; запросы — не чаще 1 в секунду):
  * ufa-jk.ru         — каталог ЖК Уфы по данным ЕИСЖС (наш.дом.рф): застройщик, домов, квартир,
                        срок сдачи, сколько домов ещё строится, район, цены.
  * ufa.chatnovosela.ru — чаты жильцов (Telegram / WhatsApp / «Соседи» / MAX) с координатами.

Результат: feed.json (схема — app/src/main/java/ru/domradar/ufa/data/Model.kt).

Запуск:  python collector/collect.py --out collector/out/feed.json
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import html
import json
import math
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

UA = "DomRadarCollector/0.1 (personal non-commercial app; 1 req/s)"
JK_BASE = "https://ufa-jk.ru"
CN_BASE = "https://ufa.chatnovosela.ru"
DELAY = 1.0

_last = 0.0


def fetch(url: str, cache: Path | None, max_age_h: float) -> str:
    """GET с вежливой паузой, повторами и локальным кэшем (чтобы не дёргать сайты при отладке)."""
    global _last
    if cache:
        f = cache / (hashlib.sha1(url.encode()).hexdigest() + ".html")
        if f.exists() and (time.time() - f.stat().st_mtime) < max_age_h * 3600:
            return f.read_text(encoding="utf-8")
    for attempt in range(3):
        wait = DELAY - (time.time() - _last)
        if wait > 0:
            time.sleep(wait)
        _last = time.time()
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept-Language": "ru"})
            with urllib.request.urlopen(req, timeout=30) as r:
                text = r.read().decode("utf-8", errors="replace")
            if cache:
                cache.mkdir(parents=True, exist_ok=True)
                f.write_text(text, encoding="utf-8")
            return text
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return ""
            err = e
        except Exception as e:  # noqa: BLE001
            err = e
        time.sleep(3 * (attempt + 1))
    raise RuntimeError(f"не удалось загрузить {url}: {err}")


def clean(x: str) -> str:
    return re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", x))).strip()


def num(s: str | None) -> float | None:
    if not s:
        return None
    m = re.search(r"[\d\s ]+(?:[.,]\d+)?", s)
    if not m:
        return None
    try:
        return float(m.group(0).replace(" ", "").replace(" ", "").replace(",", "."))
    except ValueError:
        return None


ROMAN = {"I": 1, "II": 2, "III": 3, "IV": 4}


def quarter(s: str | None) -> str | None:
    """«IV кв. 2027» → «2027-Q4»."""
    if not s:
        return None
    m = re.search(r"\b(IV|I{1,3})\s*кв\.?\s*(\d{4})", s)
    return f"{m.group(2)}-Q{ROMAN[m.group(1)]}" if m else None


def load_prev(src: str) -> dict:
    """Прошлый опубликованный список (URL или файл) — чтобы заметить, какой дом только что сдали."""
    if src.startswith("http"):
        req = urllib.request.Request(src, headers={"User-Agent": UA})
        with urllib.request.urlopen(req, timeout=30) as r:
            data = json.loads(r.read().decode("utf-8"))
    else:
        data = json.loads(Path(src).read_text(encoding="utf-8"))
    return {c["id"]: c for c in data.get("complexes", [])}


def mark_built(complexes: list[dict], prev: dict, today: str) -> int:
    """builtAt — дата, когда сборщик впервые увидел новый сданный дом в ЖК (сайты эту дату не публикуют)."""
    n = 0
    for c in complexes:
        p = prev.get(c["id"])
        if not p:
            continue
        c["builtAt"] = p.get("builtAt")
        was, now = p.get("housesBuilt"), c.get("housesBuilt")
        more_houses = was is not None and now is not None and now > was
        became_built = c["status"] == "BUILT" and p.get("status") in ("BUILDING", "PARTLY_BUILT")
        if more_houses or became_built:
            c["builtAt"] = today
            n += 1
    return n


# ---------------------------------------------------------------- ufa-jk.ru

def catalog_slugs(cache, max_age) -> list[str]:
    page = fetch(JK_BASE + "/", cache, max_age)
    return sorted(set(re.findall(r'href="/zhk/([a-z0-9\-]+)/"', page)))


def parse_jk(slug: str, page: str) -> dict | None:
    if not page:
        return None
    ld = {}
    faq = {}
    for raw in re.findall(r'<script type="application/ld\+json">(.*?)</script>', page, re.S):
        try:
            d = json.loads(raw)
        except json.JSONDecodeError:
            continue
        if d.get("@type") == "ApartmentComplex":
            ld = d
        elif d.get("@type") == "FAQPage":
            for q in d.get("mainEntity", []):
                faq[q.get("name", "")] = q.get("acceptedAnswer", {}).get("text", "")

    kv: dict[str, str] = {}
    for dl in re.findall(r'<dl class="kv[^"]*"[^>]*>(.*?)</dl>', page, re.S):
        for a, b in re.findall(r"<dt[^>]*>(.*?)</dt>\s*<dd[^>]*>(.*?)</dd>", dl, re.S):
            kv.setdefault(clean(a), clean(b))

    h1 = re.search(r"<h1[^>]*>(.*?)</h1>", page, re.S)
    name = clean(h1.group(1)) if h1 else ld.get("name", slug)
    name = re.sub(r",\s*Уфа$", "", name)
    name = re.sub(r"^ЖК\s+", "", name)

    text = clean(re.sub(r"<script.*?</script>|<style.*?</style>", " ", page, flags=re.S))

    houses = int(num(kv.get("Домов")) or 0) or None
    flats = int(num(kv.get("Квартир")) or 0) or ld.get("numberOfAccommodationUnits")

    building = None
    m = re.search(r"Строится (\d+) дом\w* из (\d+)", text)
    if m:
        building = int(m.group(1))
        houses = houses or int(m.group(2))
    elif "сдан" in (kv.get("Сдача дома") or kv.get("Сдача") or "").lower() or re.search(
        r"(уже сдан\? Да|введены в эксплуатацию\.|Все дома сданы)", text
    ):
        building = 0

    built = (houses - building) if (houses is not None and building is not None) else None
    if building == 0:
        status = "BUILT"
    elif built:
        status = "PARTLY_BUILT"
    elif building:
        status = "BUILDING"
    else:
        status = "UNKNOWN"

    top = re.search(r"Сдача\s+(.{0,40})", text)
    completion = quarter(re.search(r"Последний корпус — ([^.]+)", text).group(1)) if "Последний корпус —" in text else None
    completion = completion or (quarter(top.group(1)) if top else None)

    # Год ввода последнего сданного дома: «Сдача дома: Сдан, 2024» или «последний — в 2024».
    built_year = None
    sd = kv.get("Сдача дома") or kv.get("Сдача") or ""
    by = re.search(r"[Сс]дан\w*,?\s*(20\d\d)", sd) or re.search(r"последний — в (20\d\d)", text)
    if by:
        built_year = int(by.group(1))

    # Ближайший срок сдачи дома с точностью до месяца, «2026-12»: перенос «с 09.2026 на 12.2026»
    # бывает про ближайший дом, а «Последний корпус» — про последний. Берём самый ранний.
    next_due = None
    if status != "BUILT":
        cands = [f"{y}-{m}" for m, y in re.findall(r"с \d\d\.\d{4} на (\d\d)\.(\d{4})", text)]
        if completion:
            y, q = completion.split("-Q")
            cands.append(f"{y}-{int(q) * 3:02d}")
        next_due = min(cands) if cands else None

    delayed = None
    dm = re.search(r"Срок ввода переносился: ([^.]+(?:\.\d+[^.]*)*?)(?:, изменение| Строится|$)", text)
    if dm:
        delayed = "Срок переносили: " + dm.group(1).strip()

    price = re.search(r"Квартиры от ([\d,]+) млн", text)
    ppm = re.search(r"([\d\s ]{5,9}) ₽/м²", text)
    sold = re.search(r"Продано ([\d,]+)%", text)

    domrf = re.search(r'href="(https://наш\.дом\.рф/[^"]+)"', page)
    site = kv.get("Официальный сайт")

    geo = ld.get("geo") or {}
    note_parts = [p for p in [delayed] if p]
    return {
        "id": slug,
        "name": name,
        "altNames": [re.sub(r"^ЖК\s+", "", n) for n in ld.get("alternateName", []) if isinstance(n, str)],
        "developer": kv.get("Застройщик"),
        "district": (kv.get("Район") + " р-н") if kv.get("Район") else None,
        "microdistrict": kv.get("Микрорайон"),
        "address": kv.get("Адрес") or kv.get("Ближайшая улица"),
        "housingClass": kv.get("Класс"),
        "floors": kv.get("Этажность"),
        "status": status,
        "completion": completion,
        "housesTotal": houses,
        "housesBuilt": built,
        "builtYear": built_year,
        "nextDue": next_due,
        "builtAt": None,
        "apartments": int(flats) if flats else None,
        "priceFromRub": int(float(price.group(1).replace(",", ".")) * 1_000_000) if price else None,
        "pricePerM2": int(num(ppm.group(1))) if ppm else None,
        "soldPercent": num(sold.group(1)) if sold else None,
        "salesStart": kv.get("Старт продаж"),
        "note": "; ".join(note_parts) or None,
        "lat": geo.get("latitude"),
        "lon": geo.get("longitude"),
        "officialSite": ("https://" + site) if site and not site.startswith("http") else site,
        "domrfUrl": domrf.group(1) if domrf else None,
        # Иллюстрация ЖК на ufa-jk.ru (сгенерирована нейросетью) — запасное фото, если нет рендера застройщика.
        "illustration": (JK_BASE + ill.group(0)) if (ill := re.search(rf"/img/zhk/{re.escape(slug)}-960\.webp(?:\?v=[0-9a-f]+)?", page)) else None,
        "sources": [{"title": "ufa-jk.ru (данные ЕИСЖС)", "url": f"{JK_BASE}/zhk/{slug}/"}],
        "chats": [],
        "verified": False,
    }


# ------------------------------------------------------- ufa.chatnovosela.ru

CHAT_RE = re.compile(
    r'href="(https?://(?:t\.me|telegram\.me|web\.sosedi\.chat|chat\.whatsapp\.com|wa\.me|max\.ru|vk\.com|vk\.me)/[^"]+)"'
)


def chat_kind(url: str) -> str:
    if "t.me" in url or "telegram" in url:
        return "TELEGRAM"
    if "whatsapp" in url or "wa.me" in url:
        return "WHATSAPP"
    if "sosedi" in url:
        return "SOSEDI"
    if "max.ru" in url:
        return "MAX"
    return "OTHER"


def chat_objects(cache, max_age) -> list[dict]:
    home = fetch(CN_BASE + "/", cache, max_age)
    pts_block = re.search(r"points\s*=\s*\[(.*?)\]\s*,\s*geoObjects", home, re.S)
    pts = re.findall(r"\[\s*([\d.]+)\s*,\s*([\d.]+)\s*\]", pts_block.group(1)) if pts_block else []
    marks = re.findall(r"getPointData\((\d+),'([^']*)','([^']+)'\)", home)
    objs = []
    for idx, title, oid in marks:
        i = int(idx)
        lat, lon = (float(pts[i][0]), float(pts[i][1])) if i < len(pts) else (None, None)
        objs.append({"oid": oid, "title": html.unescape(title), "lat": lat, "lon": lon})
    return objs


def chat_details(obj: dict, cache, max_age) -> dict:
    page = fetch(f"{CN_BASE}/object/{obj['oid']}", cache, max_age)
    h1 = re.search(r"<h1[^>]*>(.*?)</h1>", page, re.S)
    name = clean(h1.group(1)) if h1 else obj["title"]
    name = re.sub(r"^Чат жильцов\s+", "", name)
    name = re.sub(r"^ЖК\s*", "", name).replace("«", "").replace("»", "").strip("\" ")
    links = []
    for u in CHAT_RE.findall(page):
        u = html.unescape(u)
        if u not in links and "chatnovosela" not in u and "/share" not in u:
            links.append(u)
    return {**obj, "name": name, "links": links, "page": f"{CN_BASE}/object/{obj['oid']}"}


# ------------------------------------------------------- novostroykachat.ru

NSC_BASE = "https://novostroykachat.ru"


def nsc_items(cache, max_age) -> list[dict]:
    """Каталог чатов ЖК Уфы: у каждого ЖК ссылка на Telegram и резервный чат в MAX."""
    page = fetch(f"{NSC_BASE}/novostroyki/ufa", cache, max_age)
    m = re.search(r'<script[^>]*id="__NUXT_DATA__"[^>]*>(.*?)</script>', page, re.S)
    if not m:
        return []
    data = json.loads(m.group(1))

    def res(v, depth=0):  # формат Nuxt: значения — индексы в общем массиве
        if depth > 8 or isinstance(v, bool) or not isinstance(v, int) or not (0 <= v < len(data)):
            return v
        v = data[v]
        if isinstance(v, dict):
            return {k: res(x, depth + 1) for k, x in v.items()}
        if isinstance(v, list):
            if v and v[0] in ("ShallowReactive", "Reactive", "Ref"):
                return res(v[1], depth + 1)
            return [res(x, depth + 1) for x in v]
        return v

    root = res(1)
    items = []
    for block in (root.get("data") or {}).values():
        if isinstance(block, dict) and isinstance(block.get("items"), list):
            items += [i for i in block["items"] if isinstance(i, dict) and i.get("region") == "ufa"]
    out = []
    for it in items:
        name = re.sub(r"^ЖК\s+", "", it.get("name") or "").strip()
        links = [u for u in (it.get("max"), it.get("tg")) if isinstance(u, str) and u.startswith("http")]
        if name and links:
            out.append({"name": name, "links": links, "page": NSC_BASE + (it.get("url") or ""), "lat": None, "lon": None})
    return out


def attach_by_name(complexes: list[dict], chats: list[dict]) -> int:
    """Привязка без координат: точное название или совпадение слов (в т.ч. «8 NEBO» ↔ «8 Небо»)."""
    attached = 0
    for ch in chats:
        variants = [ch["name"], *[p for p in re.split(r"[/(),]", ch["name"]) if p.strip()]]
        target = None
        for v in variants:
            vt = tokens(v)
            for c in complexes:
                if any(tokens(n) == vt for n in [c["name"], *c.get("altNames", [])]):
                    target = c
                    break
            if target:
                break
        if not target:
            ch["unmatched"] = True
            continue
        for u in ch["links"]:
            if all(x["url"] != u for x in target["chats"]):
                target["chats"].append({"title": ch["name"], "url": u, "kind": chat_kind(u), "via": ch["page"], "match": "name"})
                attached += 1
    return attached


# ------------------------------------------------- ufa.1kvartal.ru (дома)

KV_BASE = "https://ufa.1kvartal.ru"
# Названия на 1kvartal, которые иначе не узнать: маркетинговое имя → как ЖК называется на ufa-jk.ru.
KV_ALIASES = {"Семейный квартал Черника": "Черника"}
def _kv_field(chunk: str, pattern: str) -> str | None:
    m = re.search(pattern, chunk, re.S)
    return clean(m.group(1)) if m else None


def kvartal_houses(cache, max_age) -> list[dict]:
    """Каталог домов ufa.1kvartal.ru: по каждому дому статус («Сдан»/«Строится») и квартал ввода.

    Это единственный открытый источник, где у сданных домов указан квартал ввода, а не только год.
    """
    houses: list[dict] = []
    for n in range(1, 400):
        url = f"{KV_BASE}/categories/novostrojki/" + (f"page/{n}/" if n > 1 else "")
        page = fetch(url, cache, max_age)
        if not page:
            break
        for chunk in page.split('data-modal-title="')[1:]:
            title = html.unescape(chunk.split('"', 1)[0]).strip()
            link = _kv_field(chunk, r'data-modal-link="([^"]+)"')
            status = _kv_field(chunk, r'action_tag_wrapper[^"]*">([^<]+)<')
            place = _kv_field(chunk, r'property_card_categories_wrapper">(.*?)</div>')
            due = _kv_field(chunk, r'Срок сдачи</div>\s*([^<]*)<')
            dev = _kv_field(chunk, r'wpestate_card_agent_link" href="[^"]*">\s*([^<]+?)\s*<')
            if not (title and link and place):
                continue
            parts = [x.strip() for x in place.split(",") if x.strip()]
            if not parts or parts[0] != "Уфа":
                continue
            # «Литер 4 квартал 7 в ЖК Паруса» → дом «Литер 4 квартал 7», ЖК «Паруса»
            house, sep, jk = title.partition(" в ЖК ")
            if not sep:
                house, sep, jk = title.partition(" в МФК ")
            houses.append({
                "url": link,
                "house": house.strip() if sep else title,
                "jk": KV_ALIASES.get(jk.strip(), jk.strip()) if sep else title,
                "status": "BUILT" if (status or "").startswith("Сдан") else "BUILDING",
                "quarter": quarter(due),
                "district": (parts[1] + " р-н") if len(parts) > 1 else None,
                "microdistrict": parts[2] if len(parts) > 3 else None,
                "address": parts[-1] if len(parts) > 1 else None,
                "developer": dev,
            })
        if f"/page/{n + 1}/" not in page:
            break
    return houses


def attach_houses(complexes: list[dict], houses: list[dict]) -> tuple[int, list[str]]:
    """Привязать дома к ЖК по названию (с учётом обрезанных «Уфимский ...» и латиницы)."""
    def keyset(c):
        return [tokens(n) for n in [c["name"], *c.get("altNames", [])] if tokens(n)]

    keys = [(c, keyset(c)) for c in complexes]
    unmatched: set[str] = set()
    n = 0
    for h in houses:
        name = h["jk"]
        cut = name.endswith("...") or name.endswith("…")
        ht = tokens(name.rstrip(".…"))
        if not ht:
            continue
        variants = [ht] + [tokens(x) for x in re.findall(r"\(([^)]+)\)", name)]
        target = None
        # Сначала точное совпадение (в т.ч. по названию в скобках), потом обрезанное, потом «содержит».
        tests = [
            lambda k, v: k == v,
            lambda k, v: cut and len(v) >= 1 and k[: len(v)] == v,
            lambda k, v: len(v) >= 2 and contains_seq(k, v),
            lambda k, v: len(k) >= 2 and contains_seq(v, k),
        ]
        for test in tests:
            for v in variants:
                target = next((c for c, ks in keys if any(test(k, v) for k in ks)), None)
                if target:
                    break
            if target:
                break
        if not target:
            unmatched.add(name)
            continue
        target.setdefault("houses", [])
        if all(x["url"] != h["url"] for x in target["houses"]):
            target["houses"].append({k: h[k] for k in ("house", "status", "quarter", "url")})
            n += 1
    return n, sorted(unmatched)


def apply_houses(c: dict, today: dt.date) -> None:
    """Из домов ЖК: квартал последней сдачи (builtQuarter) и ближайший срок по строящимся домам."""
    hs = c.get("houses") or []
    built = sorted(h["quarter"] for h in hs if h["status"] == "BUILT" and h["quarter"])
    if built:
        c["builtQuarter"] = built[-1]
    lo = f"{today.year - 1}-Q{(today.month - 1) // 3 + 1}"  # не старше года — иначе срок, скорее всего, устарел
    soon = sorted(h["quarter"] for h in hs if h["status"] != "BUILT" and h["quarter"] and h["quarter"] >= lo)
    if soon and c["status"] != "BUILT":
        y, q = soon[0].split("-Q")
        m = f"{y}-{int(q) * 3:02d}"
        if not c.get("nextDue"):  # срок из ЕИСЖС (ufa-jk.ru) точнее — его не трогаем
            c["nextDue"] = m


def complexes_from_houses(houses: list[dict], names: list[str], today: dt.date) -> list[dict]:
    """ЖК, которых нет на ufa-jk.ru, но на 1kvartal у них дом сдан недавно или сдаётся вот-вот."""
    since = f"{today.year - 1}-Q1"
    q_now = (today.month - 1) // 3 + 1
    soon_till = f"{today.year + (q_now == 4)}-Q{q_now % 4 + 1}"  # текущий и следующий квартал
    out = []
    for name in names:
        if "Гостиница" in name:
            continue
        hs = [h for h in houses if h["jk"] == name]
        built = sorted(h["quarter"] for h in hs if h["status"] == "BUILT" and h["quarter"])
        due = sorted(h["quarter"] for h in hs if h["status"] != "BUILT" and h["quarter"])
        if not ((built and built[-1] >= since) or (due and due[0] <= soon_till)):
            continue
        n_built = sum(h["status"] == "BUILT" for h in hs)
        first = hs[0]
        out.append({
            "id": "kv-" + hashlib.md5(name.encode()).hexdigest()[:10],
            "name": name,
            "altNames": [],
            "developer": next((h["developer"] for h in hs if h["developer"]), None),
            "district": first["district"],
            "microdistrict": first["microdistrict"],
            "address": first["address"],
            "status": "BUILT" if n_built == len(hs) else ("PARTLY_BUILT" if n_built else "BUILDING"),
            "completion": due[-1] if due else (built[-1] if built else None),
            "housesTotal": len(hs),
            "housesBuilt": n_built,
            "builtYear": int(built[-1][:4]) if built else None,
            "nextDue": None,
            "builtAt": None,
            "apartments": None,
            "lat": None,
            "lon": None,
            "sources": [{"title": "ufa.1kvartal.ru", "url": first["url"]}],
            "houses": [{k: h[k] for k in ("house", "status", "quarter", "url")} for h in hs],
            "chats": [],
            "verified": False,
        })
    return out


# ------------------------------------------- фото, координаты, адреса, кондиционирование

NOMINATIM = "https://nominatim.openstreetmap.org/reverse"
# Серверы Overpass по очереди: основной overpass-api.de часто висит, у зеркал бывают сбои базы.
OVERPASS = [
    "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
    "https://overpass.private.coffee/api/interpreter",
    "https://overpass-api.de/api/interpreter",
]
UFA_BOX = (54.55, 55.0, 55.6, 56.4)  # lat_min, lat_max, lon_min, lon_max — всё, что вне, считаем ошибкой координат
# Признаки, что в ЖК своя (центральная) система кондиционирования — таким ЖК кондиционеры не нужны.
AC_CENTRAL = re.compile(
    r"(систем\w*\s+центрально\w*\s+кондиционир\w*|центрально\w*\s+(?:систем\w*\s+)?кондиционир\w*"
    r"|\bVRF\b|\bVRV\b|чиллер|фанкойл|мультизональн\w*\s+систем\w*\s+кондиционир\w*)",
    re.I,
)
AC_SUBPAGES = re.compile(
    r'href="([^"#]*(?:about|o-proekte|o_proekte|proekt|project|advant|preimushch|tehnolog|osobenn|harakter|specif)[^"#]*)"',
    re.I,
)
# Фото со стройки вместо рендера — не показываем (берём рендер другого дома ЖК или иллюстрацию).
BAD_PHOTOS = {"novostrojki-52684001"}
# Адреса, сверенные вручную (у строящихся домов номера в OpenStreetMap часто ещё нет): id ЖК → адрес.
ADDRESS_KNOWN = {
    "nyu-jort": "улица Орджоникидзе, 34",  # 2ГИС: «Нью-Йорт, строящийся жилой комплекс, Орджоникидзе, 34»
}
# Проверено вручную, когда сайт застройщика не читается автоматически: id → (CENTRAL|NOT_FOUND, источник).
AC_KNOWN: dict[str, tuple[str, str]] = {}


def in_ufa(lat, lon) -> bool:
    return lat is not None and lon is not None and UFA_BOX[0] < lat < UFA_BOX[1] and UFA_BOX[2] < lon < UFA_BOX[3]


def kv_house_page(url: str, cache) -> dict:
    """Со страницы дома на 1kvartal: точные координаты и фото (рендер застройщика)."""
    page = fetch(url, cache, 24 * 30)
    out: dict = {}
    m = re.search(r'data-cur_lat="([\d.]+)" data-cur_long="([\d.]+)"', page)
    if m and in_ufa(float(m.group(1)), float(m.group(2))):
        out["lat"], out["lon"] = round(float(m.group(1)), 6), round(float(m.group(2)), 6)
    ph = re.findall(r'property="og:image" content="(https://cdn\.1kvartal\.ru/[^"]+\.(?:jpe?g|png|webp))"', page)
    if ph:
        out["photo"] = ph[0]
    return out


def street_address(lat: float, lon: float, cache) -> str | None:
    """«Уссурийская улица, 31» по OpenStreetMap.

    Сначала Nominatim (здание в этой точке), если у дома ещё нет номера — ближайшее здание с номером
    в радиусе 150 м: тогда пишем «рядом с д. N», чтобы было понятно, куда ехать.
    """
    rev = fetch(f"{NOMINATIM}?format=jsonv2&lat={lat}&lon={lon}&zoom=18&addressdetails=1&accept-language=ru", cache, 24 * 90)
    try:
        d = json.loads(rev)
        a = d.get("address", {})
        if a.get("road") and a.get("house_number") and dist_m(lat, lon, float(d["lat"]), float(d["lon"])) <= 40:
            return f"{a['road']}, {a['house_number'].strip(' ?')}"
    except (json.JSONDecodeError, KeyError, ValueError):
        pass
    els = None
    for radius in (150, 500):  # стройка в чистом поле — ищем ориентир подальше
        q = f'[out:json][timeout:25];nwr(around:{radius},{lat},{lon})["addr:housenumber"]["addr:street"];out center tags 40;'
        els = overpass(q, cache)
        if els:
            break
    if not els:
        return None
    best = None
    for e in els:
        la = e.get("lat") or (e.get("center") or {}).get("lat")
        lo = e.get("lon") or (e.get("center") or {}).get("lon")
        if la is None:
            continue
        dd = dist_m(lat, lon, la, lo)
        if best is None or dd < best[0]:
            best = (dd, e["tags"]["addr:street"], e["tags"]["addr:housenumber"].strip(" ?"))
    if not best:
        return None
    dd, street, num = best
    return f"{street}, {num}" if dd <= 40 else f"{street}, рядом с д. {num}"


def overpass(q: str, cache) -> list | None:
    """Запрос к Overpass: пробуем серверы по очереди, в кэш кладём только настоящий ответ (не страницу ошибки)."""
    f = cache / ("overpass-" + hashlib.sha1(q.encode()).hexdigest() + ".json") if cache else None
    if f and f.exists():
        return json.loads(f.read_text(encoding="utf-8"))
    for url in OVERPASS:
        try:
            time.sleep(DELAY)
            req = urllib.request.Request(url + "?data=" + urllib.parse.quote(q), headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=15) as r:
                els = json.loads(r.read().decode("utf-8")).get("elements")
            if els is None:
                continue
            if f:
                f.parent.mkdir(parents=True, exist_ok=True)
                f.write_text(json.dumps(els, ensure_ascii=False), encoding="utf-8")
            return els
        except Exception:  # noqa: BLE001 — сервер висит или отдал ошибку: пробуем следующий
            continue
    return None


def ac_check(c: dict, cache) -> None:
    """Есть ли в ЖК центральное кондиционирование — ищем на сайте застройщика (главная + разделы о проекте)."""
    if c["id"] in AC_KNOWN:
        c["ac"], c["acSource"] = AC_KNOWN[c["id"]]
        return
    site = c.get("officialSite")
    if not site:
        c["ac"] = "UNKNOWN"
        return
    try:
        p = urllib.parse.urlsplit(site)
        site = p._replace(netloc=p.netloc.encode("idna").decode()).geturl()
        pages = [site]
        home = fetch(site, cache, 24 * 7)
        host = urllib.parse.urlsplit(site).netloc
        for h in AC_SUBPAGES.findall(home):
            u = urllib.parse.urljoin(site, html.unescape(h))
            if urllib.parse.urlsplit(u).netloc == host and u not in pages:
                pages.append(u)
        for u in pages[:5]:
            raw = home if u == site else fetch(u, cache, 24 * 7)
            text = re.sub(r"\s+", " ", html.unescape(re.sub(r"(?s)<(script|style)[^>]*>.*?</\1>", " ", raw)))
            m = AC_CENTRAL.search(text)
            if m:
                c["ac"], c["acSource"] = "CENTRAL", u
                c["acNote"] = clean(text[max(0, m.start() - 60): m.end() + 60])
                return
        c["ac"], c["acSource"] = "NOT_FOUND", site
    except Exception as e:  # noqa: BLE001 — сайт застройщика может не открываться
        print(f"  ! сайт {c['name']}: {e}", file=sys.stderr)
        c["ac"] = "UNKNOWN"


def _q_index(q: str) -> int:
    y, n = q.split("-Q")
    return int(y) * 4 + int(n) - 1


def is_relevant(c: dict, today: dt.date) -> bool:
    """Та же логика, что в приложении: сдача скоро/идёт или дом сдан в этом либо прошлом году."""
    if c["status"] != "BUILT":
        due = c.get("nextDue")
        if not due and c.get("completion"):
            y, q = c["completion"].split("-Q")
            due = f"{y}-{int(q) * 3:02d}"
        if due:
            y, m = map(int, due.split("-"))
            opens = dt.date(y, m, 1) - dt.timedelta(days=14)
            m2 = m + 6
            closes = dt.date(y + (m2 - 1) // 12, (m2 - 1) % 12 + 1, 28)
            if opens <= today <= closes:
                return True
    bq = c.get("builtQuarter") or (f"{c['builtYear']}-Q4" if c.get("builtYear") and c["status"] != "BUILDING" else None)
    now_q = f"{today.year}-Q{(today.month - 1) // 3 + 1}"
    return bool(bq) and f"{today.year - 1}-Q1" <= bq <= now_q


def main_house(c: dict, today: dt.date) -> dict | None:
    """Дом, ради которого ЖК в списке: ближайший к сдаче, иначе последний сданный."""
    hs = [h for h in c.get("houses", []) if h.get("quarter")]
    building = sorted((h for h in hs if h["status"] != "BUILT"), key=lambda h: h["quarter"])
    built = sorted((h for h in hs if h["status"] == "BUILT"), key=lambda h: h["quarter"])
    if c["status"] != "BUILT" and building and _q_index(building[0]["quarter"]) <= _q_index(f"{today.year}-Q{(today.month - 1) // 3 + 1}") + 1:
        return building[0]
    if built:
        return built[-1]
    return building[0] if building else None


def enrich(complexes: list[dict], prev: dict, cache, today: dt.date) -> dict:
    """Для ЖК из списка приложения: фото, координаты и адрес домов, проверка кондиционирования."""
    stats = {"relevant": 0, "with_address": 0, "with_photo": 0, "ac_central": []}
    since = f"{today.year - 1}-Q1"
    for c in complexes:
        if not is_relevant(c, today):
            continue
        stats["relevant"] += 1
        old_houses = {h["url"]: h for h in (prev.get(c["id"]) or {}).get("houses", [])}
        for h in c.get("houses", []):
            if (h.get("quarter") or "") < since and h["status"] == "BUILT":
                continue
            old = old_houses.get(h["url"], {})
            if old.get("lat") and old.get("address"):  # уже узнавали — не дёргаем сайты заново
                for k in ("lat", "lon", "photo", "address"):
                    if old.get(k) is not None:
                        h[k] = old[k]
                continue
            try:
                h.update(kv_house_page(h["url"], cache))
                if h.get("lat"):
                    h["address"] = street_address(h["lat"], h["lon"], cache)
            except Exception as e:  # noqa: BLE001
                print(f"  ! дом {h['url']}: {e}", file=sys.stderr)
        mh = main_house(c, today)
        if mh and mh.get("lat"):
            c["lat"], c["lon"] = mh["lat"], mh["lon"]
        elif not in_ufa(c.get("lat"), c.get("lon")):
            c["lat"] = c["lon"] = None
        if c["id"] in ADDRESS_KNOWN:
            c["address"] = ADDRESS_KNOWN[c["id"]]
        elif mh and mh.get("address"):
            c["address"] = mh["address"]
        elif any(h.get("address") for h in c.get("houses", [])):
            c["address"] = next(h["address"] for h in c["houses"] if h.get("address"))
        elif in_ufa(c.get("lat"), c.get("lon")):
            try:
                c["address"] = street_address(c["lat"], c["lon"], cache) or c.get("address")
            except Exception as e:  # noqa: BLE001
                print(f"  ! адрес {c['name']}: {e}", file=sys.stderr)
        if c.get("address") and not re.search(r"\d", c["address"]):
            c["address"] = None  # «Ленинский» — не адрес: без номера приложение такой ЖК не показывает
        photos = [h.get("photo") for h in ([mh] if mh else []) + c.get("houses", [])]
        good = [p for p in photos if p and not any(b in p for b in BAD_PHOTOS)]
        c["photo"] = good[0] if good else c.get("illustration")
        ac_check(c, cache)
        stats["with_address"] += bool(c.get("address") and re.search(r"\d", c["address"]))
        stats["with_photo"] += bool(c.get("photo"))
        if c.get("ac") == "CENTRAL":
            stats["ac_central"].append(c["name"])
    return stats


# ------------------------------------------------------------------ match

def norm(s: str) -> str:
    s = s.lower().replace("ё", "е")
    s = re.sub(r"\b(жк|жилой комплекс|квартал|г\.?\s*уфа)\b", " ", s)
    return re.sub(r"[^a-zа-я0-9]+", "", s)


SYNONYMS = {
    "village": "вилладж", "park": "парк", "house": "хаус", "city": "сити",
    "nebo": "небо", "atlantis": "атлантис", "urban": "урбан", "tau": "тау",
    "urbanica": "урбаника", "urman": "урман", "veter": "ветер", "мередиан": "меридиан",
    "new": "нью", "bridge": "бридж", "svoboda": "свобода", "elementum": "элементум",
    "terle": "терле", "novaland": "новаленд", "йорт": "йорт", "cristal": "кристал",
}


def tokens(s: str) -> list[str]:
    s = s.lower().replace("ё", "е")
    words = re.findall(r"[a-zа-я0-9]+", s)
    stop = {"жк", "жилой", "комплекс", "г", "уфа", "пт", "на", "ул"}
    return [SYNONYMS.get(w, w) for w in words if w not in stop]


def contains_seq(hay: list[str], needle: list[str]) -> bool:
    n = len(needle)
    return any(hay[i : i + n] == needle for i in range(len(hay) - n + 1))


def dist_m(a_lat, a_lon, b_lat, b_lon) -> float:
    if None in (a_lat, a_lon, b_lat, b_lon):
        return 1e9
    k = math.pi / 180
    x = (b_lon - a_lon) * k * math.cos((a_lat + b_lat) * k / 2)
    y = (b_lat - a_lat) * k
    return math.hypot(x, y) * 6_371_000


ADDRESS_TITLE = re.compile(r"^(г\.\s*Уфа|Уфа,|ул\.?\s|ул\s|пр-кт|улица|бульвар|б-р|проспект)", re.I)


def find_target(ch: dict, complexes: list[dict], by_name: dict[str, dict]) -> tuple[dict | None, str]:
    title = ch["name"]
    if not ADDRESS_TITLE.search(title):
        # У чата есть название ЖК — привязываем только по названию.
        variants = [title, *[p for p in re.split(r"[/(),]", title) if p.strip()]]
        for v in variants:
            n = norm(v)
            if len(n) >= 3 and n in by_name:
                return by_name[n], "name"
        # «Холмогоры Л12» → «Холмогоры»: слова названия ЖК — начало названия чата (целыми словами),
        # и чат рядом на карте. Берём ЖК с самым длинным совпадением.
        best, best_len = None, 0
        for v in variants:
            vt = tokens(v)
            for c in complexes:
                for cname in [c["name"], *c.get("altNames", [])]:
                    ct = tokens(cname)
                    d = dist_m(c["lat"], c["lon"], ch["lat"], ch["lon"])
                    if ct and len(ct) <= len(vt) and vt[: len(ct)] == ct and len("".join(ct)) >= 4:
                        ok, size = d <= 2500, len(ct)  # «Холмогоры Л12» ↔ «Холмогоры»
                    elif vt and contains_seq(ct, vt) and len("".join(vt)) >= 5:
                        ok, size = d <= 1500, len(vt)  # «Уникум» ↔ «Уникум на Коммунистической»
                    else:
                        continue
                    if ok and size > best_len:
                        best, best_len = c, size
        return (best, "name~") if best else (None, "")
    # Чат назван адресом — ищем ближайший ЖК в радиусе 250 м.
    best = min(complexes, key=lambda c: dist_m(c["lat"], c["lon"], ch["lat"], ch["lon"]))
    if dist_m(best["lat"], best["lon"], ch["lat"], ch["lon"]) <= 250:
        return best, "geo"
    return None, ""


def attach_chats(complexes: list[dict], chats: list[dict]) -> int:
    by_name: dict[str, dict] = {}
    for c in complexes:
        by_name.setdefault(norm(c["name"]), c)
    for c in complexes:
        for alt in c.get("altNames", []):
            by_name.setdefault(norm(alt), c)
    attached = 0
    for ch in chats:
        if not ch["links"]:
            continue
        target, how = find_target(ch, complexes, by_name)
        if not target:
            ch["unmatched"] = True
            continue
        for u in ch["links"]:
            if all(x["url"] != u for x in target["chats"]):
                target["chats"].append(
                    {"title": ch["name"], "url": u, "kind": chat_kind(u), "via": ch["page"], "match": how}
                )
                attached += 1
    return attached


# ------------------------------------------------------------------- main

def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="collector/out/feed.json")
    ap.add_argument("--cache", default="collector/.cache", help="папка кэша страниц ('' — без кэша)")
    ap.add_argument("--max-age-hours", type=float, default=20.0)
    ap.add_argument("--limit", type=int, default=0, help="для отладки: только N ЖК")
    ap.add_argument("--prev", default="", help="прошлый feed.json (URL или файл) — для дат сдачи домов")
    a = ap.parse_args()
    cache = Path(a.cache) if a.cache else None
    prev: dict = {}
    if a.prev:
        try:
            prev = load_prev(a.prev)
        except Exception as e:  # noqa: BLE001 — без прошлого списка потеряем даты сдачи, лучше не публиковать
            print(f"  ! не удалось загрузить прошлый список {a.prev}: {e}", file=sys.stderr)
            return 2

    slugs = catalog_slugs(cache, a.max_age_hours)
    if a.limit:
        slugs = slugs[: a.limit]
    print(f"ufa-jk.ru: {len(slugs)} ЖК", file=sys.stderr)

    complexes = []
    for n, slug in enumerate(slugs, 1):
        try:
            c = parse_jk(slug, fetch(f"{JK_BASE}/zhk/{slug}/", cache, a.max_age_hours))
        except Exception as e:  # noqa: BLE001
            print(f"  ! {slug}: {e}", file=sys.stderr)
            continue
        if c:
            complexes.append(c)
        if n % 25 == 0:
            print(f"  {n}/{len(slugs)}", file=sys.stderr)

    try:
        houses = kvartal_houses(cache, a.max_age_hours)
    except Exception as e:  # noqa: BLE001 — дополнительный источник не должен ронять сбор
        print(f"  ! 1kvartal: {e}", file=sys.stderr)
        houses = []
    n_h, kv_unmatched = attach_houses(complexes, houses)
    added = complexes_from_houses(houses, kv_unmatched, dt.date.today())
    complexes += added
    for c in complexes:
        apply_houses(c, dt.date.today())
    print(f"1kvartal: {len(houses)} домов в Уфе, привязано {n_h}, не нашли ЖК: {len(kv_unmatched)}, добавили новых ЖК: {len(added)}", file=sys.stderr)

    objs = chat_objects(cache, a.max_age_hours)
    print(f"chatnovosela: {len(objs)} объектов на карте", file=sys.stderr)
    chats = []
    for n, o in enumerate(objs, 1):
        try:
            chats.append(chat_details(o, cache, a.max_age_hours))
        except Exception as e:  # noqa: BLE001
            print(f"  ! chat {o['oid']}: {e}", file=sys.stderr)
        if n % 50 == 0:
            print(f"  {n}/{len(objs)}", file=sys.stderr)
    attached = attach_chats(complexes, chats)

    try:
        nsc = nsc_items(cache, a.max_age_hours)
    except Exception as e:  # noqa: BLE001 — второй источник не должен ронять весь сбор
        print(f"  ! novostroykachat: {e}", file=sys.stderr)
        nsc = []
    attached += attach_by_name(complexes, nsc)

    chats += nsc
    print(f"novostroykachat: {len(nsc)} ЖК с чатами", file=sys.stderr)

    today = dt.date.today().isoformat()
    if a.prev:
        print(f"сдано новых домов с прошлого сбора: {mark_built(complexes, prev, today)}", file=sys.stderr)

    st = enrich(complexes, prev, cache, dt.date.today())
    print(f"в списке приложения: {st['relevant']} ЖК, с адресом (дом): {st['with_address']}, с фото: {st['with_photo']}, "
          f"центральное кондиционирование: {st['ac_central']}", file=sys.stderr)

    feed = {
        "schemaVersion": 5,
        "updatedAt": dt.date.today().isoformat(),
        "generatedAt": dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds"),
        "complexes": sorted(complexes, key=lambda c: c["name"]),
    }
    out = Path(a.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(feed, ensure_ascii=False, indent=1), encoding="utf-8")

    with_chats = sum(1 for c in complexes if c["chats"])
    stats = {
        "complexes": len(complexes),
        "built": sum(c["status"] == "BUILT" for c in complexes),
        "partly": sum(c["status"] == "PARTLY_BUILT" for c in complexes),
        "building": sum(c["status"] == "BUILDING" for c in complexes),
        "unknown": sum(c["status"] == "UNKNOWN" for c in complexes),
        "with_developer": sum(bool(c["developer"]) for c in complexes),
        "with_apartments": sum(bool(c["apartments"]) for c in complexes),
        "with_completion": sum(bool(c["completion"]) for c in complexes),
        "chat_objects": len(chats),
        "chat_objects_with_links": sum(bool(c["links"]) for c in chats),
        "chat_links_attached": attached,
        "complexes_with_chats": with_chats,
        "ac_central": st["ac_central"],
        "just_built": sorted(c["name"] for c in complexes if c.get("builtAt") == today),
        "complexes_with_max": sum(any(ch["kind"] == "MAX" for ch in c["chats"]) for c in complexes),
    }
    report = {
        "stats": stats,
        "kvartal_unmatched": kv_unmatched,
        "unmatched_chats": sorted(c["name"] for c in chats if c.get("unmatched")),
        "status_unknown": sorted(c["name"] for c in complexes if c["status"] == "UNKNOWN"),
    }
    (out.parent / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps(stats, ensure_ascii=False), file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
