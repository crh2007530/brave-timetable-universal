"""Campus shop directory, verified-member reviews, media uploads, metrics and web admin console."""

import argparse
from contextlib import contextmanager
from datetime import date, datetime, timedelta, timezone
import hashlib
import ipaddress
import json
from pathlib import Path
import re
import secrets
import sqlite3
import threading
import time
from urllib.parse import parse_qs, urlsplit
from wsgiref.simple_server import make_server


SHOP_ID = re.compile(r"[a-z0-9_-]{1,48}")
SHOP_ROUTE = re.compile(r"/v1/shops/([a-z0-9_-]{1,48})/(reviews|my-review|corrections|event)")
REVIEW_ROUTE = re.compile(r"/v1/reviews/([a-f0-9]{32})/reports")
MEDIA_ROUTE = re.compile(r"/media/([a-f0-9]{32}\.(?:jpg|png|webp))")
ADMIN_SHOP_ROUTE = re.compile(r"/admin/api/shops/([a-z0-9_-]{1,48})")
MEMBER_TOKEN = re.compile(r"Bearer ([A-Za-z0-9_-]{43})")
MEMBER_REFERENCE = re.compile(r"[A-Za-z0-9_-]{16,96}")
PRICE = re.compile(r"[0-9]{1,4}(?:\.[0-9]{1,2})?")
PHONE_IN_TEXT = re.compile(r"(?<![0-9])1[3-9][0-9]{9}(?![0-9])")
REVIEW_REASONS = {"隐私泄露", "虚假评价", "辱骂骚扰", "广告或其他"}
METRIC_EVENTS = frozenset({"impression", "detail", "map", "deal", "perk"})
AD_SLOTS = frozenset({"none", "category_top", "featured"})
CATEGORIES = frozenset({
    "canteen", "food", "drinks", "nails", "hair", "internet_cafe", "chess_cards",
    "billiards", "beads", "board_games", "arcade", "ktv", "sports", "other",
})
PLATFORMS = {
    "meituan": ("meituan.com", "dianping.com", "meituan.net"),
    "douyin": ("douyin.com",),
}
MAX_IMAGE_BYTES = 5 * 1024 * 1024
LOCAL_ZONE = timezone(timedelta(hours=8))


class ApiError(Exception):
    def __init__(self, status, code):
        super().__init__(code)
        self.status = status


def digest(value):
    return hashlib.sha256(value.encode("utf-8")).hexdigest()


def required_text(record, key, limit):
    value = record.get(key)
    if not isinstance(value, str) or not 1 <= len(value.strip()) <= limit:
        raise ValueError(f"Invalid {key}")
    if any(ord(char) < 32 and char not in "\n\t" or 127 <= ord(char) < 160 for char in value):
        raise ValueError(f"Invalid {key}")
    return value.strip()


def optional_text(record, key, limit):
    raw = record.get(key, "")
    if raw is None or raw == "":
        return ""
    return required_text({key: raw}, key, limit)


def price(record, key):
    value = record.get(key, "")
    if value is None:
        value = ""
    if not isinstance(value, str) or (value and not PRICE.fullmatch(value)):
        raise ValueError(f"Invalid {key}")
    return value


def records(record, key, limit):
    result = record.get(key, [])
    if result is None:
        result = []
    if not isinstance(result, list) or len(result) > limit or not all(isinstance(item, dict) for item in result):
        raise ValueError(f"Invalid {key}")
    return result


def validate_image_url(raw):
    if not isinstance(raw, str):
        raise ValueError("Invalid image url")
    url = raw.strip()
    if not url:
        return ""
    if len(url) > 500 or any(c.isspace() for c in url) or "\\" in url:
        raise ValueError("Invalid image url")
    if MEDIA_ROUTE.fullmatch(url):
        return url
    link = urlsplit(url)
    if link.scheme == "https" and link.hostname and link.username is None and link.password is None:
        return url
    raise ValueError("Image URL must be /media/<file> or https://")


def validate_iso_date(raw, key):
    text = optional_text({key: raw}, key, 10)
    if not text:
        return ""
    parsed = date.fromisoformat(text)
    if parsed.isoformat() != text:
        raise ValueError(f"Invalid {key}")
    return text


def detect_image_type(data):
    if len(data) < 12 or len(data) > MAX_IMAGE_BYTES:
        return None
    if data[:3] == b"\xff\xd8\xff":
        return ".jpg", "image/jpeg"
    if data[:8] == b"\x89PNG\r\n\x1a\n":
        return ".png", "image/png"
    if data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return ".webp", "image/webp"
    return None


def platform_offer(offer):
    platform = required_text(offer, "platform", 12)
    url = required_text(offer, "url", 1000)
    link = urlsplit(url)
    domains = PLATFORMS.get(platform, ())
    host = link.hostname or ""
    if (
        link.scheme != "https" or link.username is not None or link.password is not None
        or link.port not in (None, 443) or any(char.isspace() for char in url) or "\\" in url
        or not any(host == domain or host.endswith("." + domain) for domain in domains)
    ):
        raise ValueError("Invalid platform URL")
    amount = price(offer, "priceYuan")
    checked = optional_text(offer, "checkedOn", 10)
    expiry = optional_text(offer, "validUntil", 10)
    if amount or checked or expiry:
        if not all((amount, checked, expiry)):
            raise ValueError("Prices require checkedOn and validUntil")
        checked_date, expiry_date = date.fromisoformat(checked), date.fromisoformat(expiry)
        if checked_date.isoformat() != checked or expiry_date.isoformat() != expiry or expiry_date < checked_date:
            raise ValueError("Invalid offer dates")
    return {"platform": platform, "url": url, "priceYuan": amount, "checkedOn": checked, "validUntil": expiry}


def normalize_shop(shop):
    shop_id = required_text(shop, "id", 48)
    category = required_text(shop, "category", 30)
    if not SHOP_ID.fullmatch(shop_id) or category not in CATEGORIES:
        raise ValueError(f"Invalid shop id or category: {shop_id}")
    walk = shop.get("walkMinutes")
    if walk == "":
        walk = None
    if walk is not None and (type(walk) is not int or not 1 <= walk <= 180):
        raise ValueError(f"Invalid walkMinutes: {shop_id}")
    offers = []
    for deal in records(shop, "deals", 8):
        channels = [platform_offer(offer) for offer in records(deal, "offers", 2)]
        if not channels or len({offer["platform"] for offer in channels}) != len(channels):
            raise ValueError("A deal must have distinct channels")
        offers.append({
            "title": required_text(deal, "title", 60),
            "terms": required_text(deal, "terms", 160),
            "offers": channels,
        })
    walk_from = optional_text(shop, "walkFrom", 24)
    if walk is not None and not walk_from:
        raise ValueError(f"walkMinutes requires walkFrom: {shop_id}")
    promoted = shop.get("promoted", False)
    if not isinstance(promoted, bool):
        raise ValueError(f"Invalid promoted flag: {shop_id}")
    ad_slot = optional_text(shop, "adSlot", 20) or ("featured" if promoted else "none")
    if ad_slot not in AD_SLOTS:
        raise ValueError(f"Invalid adSlot: {shop_id}")
    if ad_slot != "none":
        promoted = True
    promoted_until = validate_iso_date(shop.get("promotedUntil", ""), "promotedUntil")
    cover_url = validate_image_url(shop.get("coverUrl", "") or "")
    raw_photos = shop.get("photos", [])
    if raw_photos is None:
        raw_photos = []
    if not isinstance(raw_photos, list) or len(raw_photos) > 6:
        raise ValueError(f"Invalid photos: {shop_id}")
    photos = [u for u in (validate_image_url(item) for item in raw_photos) if u]
    return {
        "id": shop_id,
        "name": required_text(shop, "name", 40),
        "category": category,
        "area": required_text(shop, "area", 24),
        "address": optional_text(shop, "address", 80),
        "walkFrom": walk_from,
        "walkMinutes": walk,
        "averageYuan": price(shop, "averageYuan"),
        "hours": optional_text(shop, "hours", 40),
        "promoted": promoted,
        "adSlot": ad_slot,
        "promotedUntil": promoted_until,
        "perk": optional_text(shop, "perk", 80),
        "coverUrl": cover_url,
        "photos": photos,
        "deals": offers,
    }


def load_catalog_data(path):
    catalog = json.loads(Path(path).read_text(encoding="utf-8-sig"))
    if not isinstance(catalog, dict):
        raise ValueError("Catalog must be an object")
    name = required_text(catalog, "name", 40)
    merchant_contact = optional_text(catalog, "merchantContact", 80)
    entries = {}
    for raw_shop in records(catalog, "shops", 300):
        entry = normalize_shop(raw_shop)
        if entry["id"] in entries:
            raise ValueError(f"Duplicate shop id: {entry['id']}")
        entries[entry["id"]] = entry
    return name, merchant_contact, entries


def load_catalog(path):
    name, _, entries = load_catalog_data(path)
    return name, entries


def save_catalog_data(path, name, merchant_contact, entries):
    target = Path(path)
    payload = {
        "name": name,
        "merchantContact": merchant_contact,
        "shops": list(entries.values()),
    }
    tmp = target.with_suffix(target.suffix + ".tmp")
    tmp.write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    tmp.replace(target)


@contextmanager
def database_connection(path, write=False):
    connection = sqlite3.connect(path, timeout=5, isolation_level=None)
    connection.row_factory = sqlite3.Row
    connection.execute("PRAGMA foreign_keys = ON")
    connection.execute("PRAGMA busy_timeout = 5000")
    try:
        if write:
            connection.execute("BEGIN IMMEDIATE")
        yield connection
        if write and connection.in_transaction:
            connection.execute("COMMIT")
    except Exception:
        if write and connection.in_transaction:
            connection.execute("ROLLBACK")
        raise
    finally:
        connection.close()


def initialize(path):
    with database_connection(path) as connection:
        connection.execute("PRAGMA journal_mode = WAL")
        connection.executescript("""
            CREATE TABLE IF NOT EXISTS guide_accounts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                member_ref TEXT NOT NULL UNIQUE,
                token_hash TEXT NOT NULL UNIQUE,
                nickname TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS guide_nickname_requests (
                account_id INTEGER PRIMARY KEY REFERENCES guide_accounts(id) ON DELETE CASCADE,
                nickname TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS guide_reviews (
                public_id TEXT NOT NULL UNIQUE,
                shop_id TEXT NOT NULL,
                account_id INTEGER NOT NULL REFERENCES guide_accounts(id) ON DELETE CASCADE,
                text TEXT NOT NULL,
                paid_yuan TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                status TEXT NOT NULL,
                PRIMARY KEY (shop_id, account_id)
            );
            CREATE INDEX IF NOT EXISTS guide_reviews_public ON guide_reviews(shop_id, status, updated_at DESC, public_id DESC);
            CREATE TABLE IF NOT EXISTS guide_reports (
                id TEXT PRIMARY KEY,
                shop_id TEXT NOT NULL,
                review_id TEXT,
                reason TEXT NOT NULL,
                details TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                resolved INTEGER NOT NULL DEFAULT 0
            );
            CREATE TABLE IF NOT EXISTS guide_report_limits (
                visitor TEXT NOT NULL,
                window INTEGER NOT NULL,
                requests INTEGER NOT NULL,
                PRIMARY KEY (visitor, window)
            );
            CREATE TABLE IF NOT EXISTS guide_metrics (
                shop_id TEXT NOT NULL,
                day TEXT NOT NULL,
                event_type TEXT NOT NULL,
                count INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (shop_id, day, event_type)
            );
            CREATE TABLE IF NOT EXISTS guide_submissions (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                category TEXT NOT NULL,
                area TEXT NOT NULL,
                address TEXT NOT NULL,
                average_yuan TEXT NOT NULL,
                recommend_note TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending'
            );
        """)


def read_raw_body(environ, limit):
    try:
        size = int(environ.get("CONTENT_LENGTH") or 0)
    except ValueError as error:
        raise ApiError("400 Bad Request", "invalid_length") from error
    if size < 0 or size > limit:
        raise ApiError("413 Payload Too Large", "body_too_large")
    return environ["wsgi.input"].read(size) if size else b""


def read_json(environ, limit=65536):
    raw = read_raw_body(environ, limit)
    data = json.loads(raw.decode("utf-8")) if raw else {}
    if not isinstance(data, dict):
        raise ValueError("JSON body must be an object")
    return data


def require_account(connection, environ):
    match = MEMBER_TOKEN.fullmatch(environ.get("HTTP_AUTHORIZATION", ""))
    if not match:
        raise ApiError("401 Unauthorized", "missing_access_code")
    account = connection.execute(
        "SELECT id, nickname FROM guide_accounts WHERE token_hash = ?", (digest(match[1]),)
    ).fetchone()
    if account is None:
        raise ApiError("401 Unauthorized", "invalid_access_code")
    return account


def serialize_review(row, summary=False, private=False):
    result = {
        "id": row["public_id"],
        "nickname": row["nickname"],
        "text": row["text"][:100] if summary else row["text"],
        "paidYuan": row["paid_yuan"],
        "postedOn": datetime.fromtimestamp(row["updated_at"], LOCAL_ZONE).date().isoformat(),
    }
    if private:
        result["status"] = row["status"]
    return result


def today_iso():
    return datetime.now(LOCAL_ZONE).date().isoformat()


def apply_promotion_schedule(shop, today_str):
    until = shop.get("promotedUntil", "")
    if until and until < today_str:
        return {**shop, "promoted": False, "adSlot": "none"}
    return shop


def create_app(
    catalog_path,
    database,
    reviews_enabled=False,
    trust_loopback_real_ip=False,
    media_dir=None,
    admin_token=None,
):
    state_lock = threading.RLock()
    catalog_file = Path(catalog_path)
    media_root = Path(media_dir) if media_dir else catalog_file.parent / "media"
    admin_html_path = Path(__file__).with_name("admin_panel.html")

    init_name, init_contact, init_shops = load_catalog_data(catalog_file)
    state = {"name": init_name, "merchantContact": init_contact, "shops": init_shops}
    initialize(database)
    report_salt = secrets.token_hex(24)

    def require_admin(environ):
        if not admin_token:
            raise ApiError("403 Forbidden", "admin_disabled")
        auth = environ.get("HTTP_AUTHORIZATION", "")
        if not auth.startswith("Bearer "):
            raise ApiError("401 Unauthorized", "missing_admin_token")
        provided = auth[7:].strip()
        if not secrets.compare_digest(provided, admin_token):
            raise ApiError("401 Unauthorized", "invalid_admin_token")

    def directory():
        today_str = today_iso()
        with state_lock:
            dir_name = state["name"]
            dir_contact = state["merchantContact"]
            snapshot = dict(state["shops"])
        with database_connection(database) as connection:
            rows = connection.execute("""
                WITH ranked AS (
                    SELECT *, COUNT(*) OVER (PARTITION BY shop_id) AS total,
                           ROW_NUMBER() OVER (PARTITION BY shop_id ORDER BY updated_at DESC, public_id DESC) AS position
                    FROM guide_reviews WHERE status = 'public'
                )
                SELECT ranked.*, guide_accounts.nickname FROM ranked
                JOIN guide_accounts ON guide_accounts.id = ranked.account_id
                WHERE position = 1
            """)
            summaries = {row["shop_id"]: row for row in rows}
        results = []
        for shop_id, raw_shop in snapshot.items():
            shop = apply_promotion_schedule(raw_shop, today_str)
            summary = summaries.get(shop_id)
            results.append(shop | {
                "reviewCount": summary["total"] if summary else 0,
                "latestReview": serialize_review(summary, summary=True) if summary else None,
            })
        return {
            "name": dir_name,
            "merchantContact": dir_contact,
            "shops": results,
            "reviewsEnabled": reviews_enabled,
            "reportsEnabled": True,
        }

    def list_reviews(shop_id, environ):
        params = parse_qs(environ.get("QUERY_STRING", ""))
        cursor = params.get("before", [""])[0]
        if cursor and not re.fullmatch(r"[0-9]{1,14}:[a-f0-9]{32}", cursor):
            raise ApiError("400 Bad Request", "invalid_cursor")
        timestamp, _, cursor_id = cursor.partition(":")
        with database_connection(database) as connection:
            rows = connection.execute("""
                SELECT guide_reviews.*, guide_accounts.nickname
                FROM guide_reviews JOIN guide_accounts ON guide_accounts.id = guide_reviews.account_id
                WHERE shop_id = ? AND status = 'public'
                  AND (? = '' OR (updated_at, public_id) < (?, ?))
                ORDER BY updated_at DESC, public_id DESC LIMIT 31
            """, (shop_id, cursor, int(timestamp or 0), cursor_id)).fetchall()
        results = rows[:30]
        next_cursor = f"{results[-1]['updated_at']}:{results[-1]['public_id']}" if len(rows) > 30 else None
        return {"reviews": [serialize_review(row) for row in results], "nextCursor": next_cursor}

    def own_review(environ, shop_id, method):
        with database_connection(database, write=method != "GET") as connection:
            member = require_account(connection, environ)
            if method == "GET":
                row = connection.execute("""
                    SELECT guide_reviews.*, guide_accounts.nickname FROM guide_reviews
                    JOIN guide_accounts ON guide_accounts.id = guide_reviews.account_id
                    WHERE shop_id = ? AND account_id = ?
                """, (shop_id, member["id"])).fetchone()
                return "200 OK", {"review": serialize_review(row, private=True) if row else None}
            if method == "DELETE":
                connection.execute("DELETE FROM guide_reviews WHERE shop_id = ? AND account_id = ?", (shop_id, member["id"]))
                return "204 No Content", None
            if not reviews_enabled:
                raise ApiError("403 Forbidden", "reviews_closed")
            review = read_json(environ)
            text = required_text(review, "text", 400)
            if PHONE_IN_TEXT.search(text):
                raise ValueError("Possible personal information")
            amount = price(review, "paidYuan")
            connection.execute("""
                INSERT INTO guide_reviews (public_id, shop_id, account_id, text, paid_yuan, updated_at, status)
                VALUES (?, ?, ?, ?, ?, ?, 'pending')
                ON CONFLICT (shop_id, account_id) DO UPDATE SET
                    public_id = excluded.public_id, text = excluded.text, paid_yuan = excluded.paid_yuan,
                    updated_at = excluded.updated_at, status = 'pending'
            """, (secrets.token_hex(16), shop_id, member["id"], text, amount, int(time.time())))
            return "204 No Content", None

    def profile(environ, method):
        with database_connection(database, write=method != "GET") as connection:
            member = require_account(connection, environ)
            if method == "DELETE":
                connection.execute("DELETE FROM guide_accounts WHERE id = ?", (member["id"],))
                return "204 No Content", None
            if method == "PUT":
                nickname = required_text(read_json(environ), "nickname", 12)
                if (
                    not re.fullmatch(r"[\u3400-\u9fffA-Za-z0-9 _-]{2,12}", nickname)
                    or nickname.isdigit() or PHONE_IN_TEXT.search(nickname)
                    or re.search(r"官方|管理员|客服|商家|official|admin|support", nickname, re.IGNORECASE)
                ):
                    raise ValueError("Invalid nickname")
                if nickname == member["nickname"]:
                    connection.execute("DELETE FROM guide_nickname_requests WHERE account_id = ?", (member["id"],))
                else:
                    connection.execute("""
                        INSERT INTO guide_nickname_requests (account_id, nickname) VALUES (?, ?)
                        ON CONFLICT(account_id) DO UPDATE SET nickname = excluded.nickname
                    """, (member["id"], nickname))
            pending = connection.execute(
                "SELECT nickname FROM guide_nickname_requests WHERE account_id = ?", (member["id"],)
            ).fetchone()
            return "200 OK", {"nickname": member["nickname"], "pendingNickname": pending["nickname"] if pending else ""}

    def client_ip(environ):
        peer = environ.get("REMOTE_ADDR", "")
        if trust_loopback_real_ip and peer in {"127.0.0.1", "::1"}:
            try:
                peer = str(ipaddress.ip_address(environ.get("HTTP_X_REAL_IP", "")))
            except ValueError:
                pass
        return peer

    def record_metric(environ, shop_id):
        payload = read_json(environ, limit=2048)
        event = required_text(payload, "event", 20)
        if event not in METRIC_EVENTS:
            raise ValueError("Invalid event")
        day = today_iso()
        with database_connection(database, write=True) as connection:
            connection.execute("""
                INSERT INTO guide_metrics (shop_id, day, event_type, count) VALUES (?, ?, ?, 1)
                ON CONFLICT(shop_id, day, event_type) DO UPDATE SET count = count + 1
            """, (shop_id, day, event))
        return "204 No Content", None

    def submit_shop(environ):
        payload = read_json(environ)
        shop_name = required_text(payload, "name", 40)
        category = required_text(payload, "category", 30)
        if category not in CATEGORIES:
            raise ValueError("Invalid category")
        area = required_text(payload, "area", 24)
        address = optional_text(payload, "address", 80)
        avg = price(payload, "averageYuan")
        note = optional_text(payload, "recommendNote", 200)
        if PHONE_IN_TEXT.search(shop_name) or PHONE_IN_TEXT.search(note) or PHONE_IN_TEXT.search(address):
            raise ValueError("Possible personal information")
        now = int(time.time())
        window = now // 3600
        visitor = digest(report_salt + "submit:" + client_ip(environ))
        with database_connection(database, write=True) as connection:
            connection.execute("DELETE FROM guide_report_limits WHERE window < ?", (window,))
            limit = connection.execute("""
                INSERT INTO guide_report_limits (visitor, window, requests) VALUES (?, ?, 1)
                ON CONFLICT(visitor, window) DO UPDATE SET requests = requests + 1
                RETURNING requests
            """, (visitor, window)).fetchone()[0]
            if limit > 10:
                raise ApiError("429 Too Many Requests", "submit_rate_limit")
            connection.execute("""
                INSERT INTO guide_submissions (id, name, category, area, address, average_yuan, recommend_note, created_at, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'pending')
            """, (secrets.token_hex(16), shop_name, category, area, address, avg, note, now))
        return "204 No Content", None

    def report(environ, shop_id=None, review_id=None):
        payload = read_json(environ)
        reason = required_text(payload, "reason", 30) if review_id else "店铺信息有误"
        details = optional_text(payload, "details", 240) if review_id else required_text(payload, "details", 240)
        if review_id and reason not in REVIEW_REASONS:
            raise ValueError("Invalid reason")
        if PHONE_IN_TEXT.search(details):
            raise ValueError("Possible personal information")
        now = int(time.time())
        window = now // 3600
        visitor = digest(report_salt + client_ip(environ))
        with state_lock:
            known_shops = set(state["shops"].keys())
        with database_connection(database, write=True) as connection:
            if review_id:
                row = connection.execute(
                    "SELECT shop_id FROM guide_reviews WHERE public_id = ? AND status = 'public'", (review_id,)
                ).fetchone()
                if row is None or row["shop_id"] not in known_shops:
                    raise ApiError("404 Not Found", "review_unavailable")
                shop_id = row["shop_id"]
            connection.execute("DELETE FROM guide_report_limits WHERE window < ?", (window,))
            limit = connection.execute("""
                INSERT INTO guide_report_limits (visitor, window, requests) VALUES (?, ?, 1)
                ON CONFLICT(visitor, window) DO UPDATE SET requests = requests + 1
                RETURNING requests
            """, (visitor, window)).fetchone()[0]
            if limit > 20:
                raise ApiError("429 Too Many Requests", "report_rate_limit")
            connection.execute("""
                INSERT INTO guide_reports (id, shop_id, review_id, reason, details, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
            """, (secrets.token_hex(16), shop_id, review_id, reason, details, now))
        return "204 No Content", None

    # --- 管理员后台接口（手机/电脑浏览器直接录店、传图、查战报、审评价） ---

    def admin_get_catalog():
        with state_lock:
            return {
                "name": state["name"],
                "merchantContact": state["merchantContact"],
                "shops": list(state["shops"].values()),
            }

    def admin_update_settings(environ):
        payload = read_json(environ)
        with state_lock:
            new_name = required_text(payload, "name", 40) if "name" in payload else state["name"]
            new_contact = optional_text(payload, "merchantContact", 80) if "merchantContact" in payload else state["merchantContact"]
            state["name"] = new_name
            state["merchantContact"] = new_contact
            save_catalog_data(catalog_file, state["name"], state["merchantContact"], state["shops"])
        return "200 OK", admin_get_catalog()

    def admin_upsert_shop(environ):
        payload = read_json(environ, limit=131072)
        entry = normalize_shop(payload)
        with state_lock:
            state["shops"][entry["id"]] = entry
            save_catalog_data(catalog_file, state["name"], state["merchantContact"], state["shops"])
        return "200 OK", {"shop": entry}

    def admin_delete_shop(shop_id):
        with state_lock:
            if shop_id not in state["shops"]:
                raise ApiError("404 Not Found", "shop_not_found")
            del state["shops"][shop_id]
            save_catalog_data(catalog_file, state["name"], state["merchantContact"], state["shops"])
        return "204 No Content", None

    def admin_upload_image(environ):
        raw = read_raw_body(environ, MAX_IMAGE_BYTES)
        detected = detect_image_type(raw)
        if detected is None:
            raise ApiError("400 Bad Request", "unsupported_image")
        ext, _ = detected
        media_root.mkdir(parents=True, exist_ok=True)
        filename = secrets.token_hex(16) + ext
        (media_root / filename).write_bytes(raw)
        return "200 OK", {"url": f"/media/{filename}", "size": len(raw)}

    def admin_stats(environ):
        params = parse_qs(environ.get("QUERY_STRING", ""))
        try:
            days = max(1, min(365, int(params.get("days", ["30"])[0])))
        except ValueError:
            days = 30
        since = (datetime.now(LOCAL_ZONE).date() - timedelta(days=days - 1)).isoformat()
        with state_lock:
            shop_names = {sid: s["name"] for sid, s in state["shops"].items()}
        with database_connection(database) as connection:
            period_rows = connection.execute("""
                SELECT shop_id, event_type, SUM(count) AS total
                FROM guide_metrics WHERE day >= ?
                GROUP BY shop_id, event_type
            """, (since,)).fetchall()
            all_rows = connection.execute("""
                SELECT shop_id, event_type, SUM(count) AS total
                FROM guide_metrics GROUP BY shop_id, event_type
            """).fetchall()
        stats = {}
        for sid, sname in shop_names.items():
            stats[sid] = {
                "shopId": sid,
                "name": sname,
                "period": {e: 0 for e in METRIC_EVENTS},
                "total": {e: 0 for e in METRIC_EVENTS},
            }
        for row in period_rows:
            if row["shop_id"] in stats and row["event_type"] in METRIC_EVENTS:
                stats[row["shop_id"]]["period"][row["event_type"]] = row["total"]
        for row in all_rows:
            if row["shop_id"] in stats and row["event_type"] in METRIC_EVENTS:
                stats[row["shop_id"]]["total"][row["event_type"]] = row["total"]
        return "200 OK", {"days": days, "since": since, "shops": list(stats.values())}

    def admin_queue():
        with database_connection(database) as connection:
            pending = connection.execute("""
                SELECT public_id, shop_id, nickname, text, paid_yuan FROM guide_reviews
                JOIN guide_accounts ON guide_reviews.account_id = guide_accounts.id
                WHERE status = 'pending' ORDER BY updated_at, public_id LIMIT 100
            """)
            reports = connection.execute("""
                SELECT guide_reports.id, guide_reports.shop_id, review_id, reason, details,
                       guide_reviews.text AS current_review
                FROM guide_reports LEFT JOIN guide_reviews ON review_id = public_id
                WHERE resolved = 0 ORDER BY created_at LIMIT 100
            """)
            nicknames = connection.execute("""
                SELECT account_id, guide_accounts.nickname AS current_nickname,
                       guide_nickname_requests.nickname AS requested_nickname
                FROM guide_nickname_requests JOIN guide_accounts ON guide_accounts.id = account_id
                ORDER BY account_id LIMIT 100
            """)
            submissions = connection.execute("""
                SELECT id, name, category, area, address, average_yuan, recommend_note, created_at
                FROM guide_submissions WHERE status = 'pending'
                ORDER BY created_at ASC LIMIT 100
            """)
            return "200 OK", {
                "pendingReviews": [dict(row) for row in pending],
                "pendingNicknames": [dict(row) for row in nicknames],
                "openReports": [dict(row) for row in reports],
                "pendingSubmissions": [dict(row) for row in submissions],
            }

    def admin_moderate(environ):
        payload = read_json(environ)
        action = required_text(payload, "action", 30)
        if action == "issue-code":
            ref = optional_text(payload, "memberReference", 96) or ("m_" + secrets.token_hex(16))
            token = issue_verified_access(database, ref)
            return "200 OK", {"memberReference": ref, "accessCode": token}
        with database_connection(database, write=True) as connection:
            if action in {"approve", "reject"}:
                rev_id = required_text(payload, "id", 64)
                status = "public" if action == "approve" else "rejected"
                cur = connection.execute("UPDATE guide_reviews SET status = ? WHERE public_id = ?", (status, rev_id))
                if not cur.rowcount:
                    raise ApiError("404 Not Found", "review_not_found")
            elif action == "resolve-report":
                rep_id = required_text(payload, "id", 64)
                cur = connection.execute("UPDATE guide_reports SET resolved = 1 WHERE id = ?", (rep_id,))
                if not cur.rowcount:
                    raise ApiError("404 Not Found", "report_not_found")
            elif action in {"approve-nickname", "reject-nickname"}:
                account_id = payload.get("accountId")
                nick = required_text(payload, "nickname", 24)
                if type(account_id) is not int:
                    raise ValueError("Invalid accountId")
                req = connection.execute(
                    "SELECT nickname FROM guide_nickname_requests WHERE account_id = ?", (account_id,)
                ).fetchone()
                if req is None or req["nickname"] != nick:
                    raise ApiError("404 Not Found", "nickname_request_changed")
                if action == "approve-nickname":
                    connection.execute("UPDATE guide_accounts SET nickname = ? WHERE id = ?", (nick, account_id))
                connection.execute("DELETE FROM guide_nickname_requests WHERE account_id = ?", (account_id,))
            elif action == "approve-submission":
                sub_id = required_text(payload, "id", 64)
                row = connection.execute(
                    "SELECT * FROM guide_submissions WHERE id = ? AND status = 'pending'", (sub_id,)
                ).fetchone()
                if row is None:
                    raise ApiError("404 Not Found", "submission_not_found")
                custom_id = optional_text(payload, "shopId", 48)
                shop_id = custom_id if custom_id and SHOP_ID.fullmatch(custom_id) else f"u_{sub_id[:10]}"
                entry = normalize_shop({
                    "id": shop_id,
                    "name": row["name"],
                    "category": row["category"],
                    "area": row["area"],
                    "address": row["address"],
                    "averageYuan": row["average_yuan"],
                    "perk": "",
                    "promoted": False,
                    "adSlot": "none",
                })
                with state_lock:
                    if entry["id"] in state["shops"]:
                        entry["id"] = f"u_{secrets.token_hex(5)}"
                    state["shops"][entry["id"]] = entry
                    save_catalog_data(catalog_file, state["name"], state["merchantContact"], state["shops"])
                connection.execute("UPDATE guide_submissions SET status = 'approved' WHERE id = ?", (sub_id,))
                return "200 OK", {"shop": entry}
            elif action == "reject-submission":
                sub_id = required_text(payload, "id", 64)
                cur = connection.execute("UPDATE guide_submissions SET status = 'rejected' WHERE id = ?", (sub_id,))
                if not cur.rowcount:
                    raise ApiError("404 Not Found", "submission_not_found")
            else:
                raise ValueError("Unknown moderation action")
        return "204 No Content", None

    def route(environ):
        path, method = environ["PATH_INFO"], environ["REQUEST_METHOD"]
        if path == "/v1/directory" and method == "GET":
            return "200 OK", directory()
        if path == "/v1/submissions" and method == "POST":
            return submit_shop(environ)
        if path == "/v1/profile" and method in {"GET", "PUT", "DELETE"}:
            return profile(environ, method)
        shop_match = SHOP_ROUTE.fullmatch(path)
        if shop_match:
            shop_id, action = shop_match.groups()
            with state_lock:
                exists = shop_id in state["shops"]
            if exists:
                if action == "reviews" and method == "GET":
                    return "200 OK", list_reviews(shop_id, environ)
                if action == "my-review" and method in {"GET", "PUT", "DELETE"}:
                    return own_review(environ, shop_id, method)
                if action == "corrections" and method == "POST":
                    return report(environ, shop_id=shop_id)
                if action == "event" and method == "POST":
                    return record_metric(environ, shop_id)
        review = REVIEW_ROUTE.fullmatch(path)
        if review and method == "POST":
            return report(environ, review_id=review[1])

        # 管理员 API
        if path.startswith("/admin/api/"):
            require_admin(environ)
            if path == "/admin/api/catalog" and method == "GET":
                return "200 OK", admin_get_catalog()
            if path == "/admin/api/settings" and method == "PUT":
                return admin_update_settings(environ)
            if path == "/admin/api/shops" and method == "POST":
                return admin_upsert_shop(environ)
            admin_shop = ADMIN_SHOP_ROUTE.fullmatch(path)
            if admin_shop and method == "DELETE":
                return admin_delete_shop(admin_shop[1])
            if path == "/admin/api/upload" and method == "POST":
                return admin_upload_image(environ)
            if path == "/admin/api/stats" and method == "GET":
                return admin_stats(environ)
            if path == "/admin/api/queue" and method == "GET":
                return admin_queue()
            if path == "/admin/api/moderate" and method == "POST":
                return admin_moderate(environ)

        raise ApiError("404 Not Found", "not_found")

    def application(environ, start_response):
        path = environ.get("PATH_INFO", "")
        method = environ.get("REQUEST_METHOD", "GET")

        # 托管图片媒体文件
        media = MEDIA_ROUTE.fullmatch(path)
        if media and method == "GET":
            file_path = media_root / media[1]
            if file_path.is_file():
                raw = file_path.read_bytes()
                ctype = {".jpg": "image/jpeg", ".png": "image/png", ".webp": "image/webp"}[file_path.suffix]
                start_response("200 OK", [
                    ("Content-Type", ctype),
                    ("Content-Length", str(len(raw))),
                    ("Cache-Control", "public, max-age=86400"),
                    ("X-Content-Type-Options", "nosniff"),
                ])
                return [raw]

        # 手机可用的网页运营后台
        if path in {"/admin", "/admin/"} and method == "GET":
            if not admin_token:
                body = b"Admin console is disabled. Start server with --admin-token."
                start_response("403 Forbidden", [("Content-Type", "text/plain; charset=utf-8"), ("Content-Length", str(len(body)))])
                return [body]
            html = admin_html_path.read_bytes() if admin_html_path.is_file() else b"<h1>admin_panel.html missing</h1>"
            start_response("200 OK", [
                ("Content-Type", "text/html; charset=utf-8"),
                ("Content-Length", str(len(html))),
                ("Cache-Control", "no-store"),
                ("X-Content-Type-Options", "nosniff"),
            ])
            return [html]

        try:
            status, payload = route(environ)
        except ApiError as error:
            status, payload = error.status, {"error": str(error)}
        except (ValueError, UnicodeError):
            status, payload = "400 Bad Request", {"error": "invalid_input"}
        except sqlite3.OperationalError as error:
            if error.sqlite_errorcode not in {sqlite3.SQLITE_BUSY, sqlite3.SQLITE_LOCKED}:
                raise
            status, payload = "503 Service Unavailable", {"error": "temporarily_unavailable"}
        headers = [
            ("Cache-Control", "no-store"),
            ("X-Content-Type-Options", "nosniff"),
        ]
        if payload is None:
            start_response(status, headers)
            return []
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        headers.extend([
            ("Content-Type", "application/json; charset=utf-8"),
            ("Content-Length", str(len(body))),
        ])
        start_response(status, headers)
        return [body]

    return application


def issue_verified_access(database, member_reference):
    if not MEMBER_REFERENCE.fullmatch(member_reference):
        raise ValueError("Use an opaque verified member reference, 16–96 characters")
    reference = digest(member_reference)
    token = secrets.token_urlsafe(32)
    with database_connection(database, write=True) as connection:
        connection.execute("""
            INSERT INTO guide_accounts (member_ref, token_hash, nickname) VALUES (?, ?, ?)
            ON CONFLICT(member_ref) DO UPDATE SET token_hash = excluded.token_hash
        """, (reference, digest(token), "校园同学" + reference[:6]))
    return token


def moderation(args):
    initialize(args.database)
    if args.action == "issue-verified-access":
        print(issue_verified_access(args.database, args.member_reference))
        return
    with database_connection(args.database, write=True) as connection:
        if args.action == "queue":
            pending = connection.execute("""
                SELECT public_id, shop_id, nickname, text, paid_yuan FROM guide_reviews
                JOIN guide_accounts ON guide_reviews.account_id = guide_accounts.id
                WHERE status = 'pending' ORDER BY updated_at, public_id LIMIT 100
            """)
            reports = connection.execute("""
                SELECT guide_reports.id, guide_reports.shop_id, review_id, reason, details,
                       guide_reviews.text AS current_review
                FROM guide_reports LEFT JOIN guide_reviews ON review_id = public_id
                WHERE resolved = 0 ORDER BY created_at LIMIT 100
            """)
            nicknames = connection.execute("""
                SELECT account_id, guide_accounts.nickname AS current_nickname,
                       guide_nickname_requests.nickname AS requested_nickname
                FROM guide_nickname_requests JOIN guide_accounts ON guide_accounts.id = account_id
                ORDER BY account_id LIMIT 100
            """)
            print(json.dumps({
                "pendingReviews": [dict(row) for row in pending],
                "pendingNicknames": [dict(row) for row in nicknames],
                "openReports": [dict(row) for row in reports],
            }, ensure_ascii=False, indent=2))
        elif args.action in {"approve", "reject"}:
            status = "public" if args.action == "approve" else "rejected"
            cursor = connection.execute(
                "UPDATE guide_reviews SET status = ? WHERE public_id = ?", (status, args.id)
            )
            if not cursor.rowcount:
                raise SystemExit("Review revision not found")
        elif args.action == "resolve-report":
            cursor = connection.execute("UPDATE guide_reports SET resolved = 1 WHERE id = ?", (args.id,))
            if not cursor.rowcount:
                raise SystemExit("Report not found")
        elif args.action in {"approve-nickname", "reject-nickname"}:
            request = connection.execute(
                "SELECT nickname FROM guide_nickname_requests WHERE account_id = ?", (args.account_id,)
            ).fetchone()
            if request is None or request["nickname"] != args.nickname:
                raise SystemExit("Nickname request changed or was removed")
            if args.action == "approve-nickname":
                connection.execute("UPDATE guide_accounts SET nickname = ? WHERE id = ?", (args.nickname, args.account_id))
            connection.execute("DELETE FROM guide_nickname_requests WHERE account_id = ?", (args.account_id,))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--database", required=True)
    parser.add_argument("--catalog")
    parser.add_argument("--media-dir")
    parser.add_argument("--admin-token")
    parser.add_argument("--port", default=8091, type=int)
    parser.add_argument("--enable-reviews", action="store_true")
    parser.add_argument("--trust-loopback-real-ip", action="store_true")
    actions = parser.add_subparsers(dest="action")
    actions.add_parser("queue")
    actions.add_parser("issue-verified-access").add_argument("member_reference")
    for action in ("approve", "reject", "resolve-report"):
        actions.add_parser(action).add_argument("id")
    for action in ("approve-nickname", "reject-nickname"):
        nickname_action = actions.add_parser(action)
        nickname_action.add_argument("account_id", type=int)
        nickname_action.add_argument("nickname")
    args = parser.parse_args()
    if args.action:
        moderation(args)
        return
    if not args.catalog:
        parser.error("--catalog is required when serving")
    app = create_app(
        args.catalog,
        args.database,
        reviews_enabled=args.enable_reviews,
        trust_loopback_real_ip=args.trust_loopback_real_ip,
        media_dir=args.media_dir,
        admin_token=args.admin_token,
    )
    with make_server("127.0.0.1", args.port, app) as server:
        server.serve_forever()


if __name__ == "__main__":
    main()
