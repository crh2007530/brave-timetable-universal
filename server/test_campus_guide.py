import argparse
from contextlib import redirect_stdout
import io
import json
from pathlib import Path
import tempfile
import unittest
from wsgiref.validate import validator

from campus_guide import create_app, database_connection, issue_verified_access, load_catalog, moderation


class CampusGuideTests(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.db = Path(work.name) / "guide.sqlite3"
        self.catalog = Path(work.name) / "shops.json"
        self.catalog.write_text(json.dumps({
            "name": "店铺测试目录",
            "shops": [{
                "id": "pool", "name": "台球测试店", "category": "billiards", "area": "东门",
                "address": "测试地址", "hours": "14:00–22:00",
                "walkFrom": "东门", "walkMinutes": 8, "averageYuan": "25", "promoted": True,
                "deals": [{
                    "title": "平日 1 小时", "terms": "同一台型，平日 14:00–17:00 使用",
                    "offers": [
                        {"platform": "meituan", "url": "https://www.meituan.com/"},
                        {"platform": "douyin", "url": "https://www.douyin.com/"},
                    ],
                }],
            }],
        }, ensure_ascii=False), encoding="utf-8")
        self.app = validator(create_app(self.catalog, self.db, reviews_enabled=True))
        self.token = issue_verified_access(self.db, "random_test_id_of_member_a")
        self.second_token = issue_verified_access(self.db, "random_test_id_of_member_b")
        self.review = {"text": "试打了一小时", "paidYuan": "25.50"}

    def request(self, method, path, payload=None, token=None, remote="127.0.0.1"):
        path, _, query = path.partition("?")
        data = json.dumps(payload).encode() if payload is not None else b""
        environ = {
            "REQUEST_METHOD": method,
            "SCRIPT_NAME": "",
            "PATH_INFO": path,
            "QUERY_STRING": query,
            "SERVER_NAME": "localhost",
            "SERVER_PORT": "8091",
            "SERVER_PROTOCOL": "HTTP/1.1",
            "REMOTE_ADDR": remote,
            "wsgi.input": io.BytesIO(data),
            "wsgi.errors": io.StringIO(),
            "wsgi.version": (1, 0),
            "wsgi.url_scheme": "http",
            "wsgi.multithread": False,
            "wsgi.multiprocess": False,
            "wsgi.run_once": False,
        }
        if data:
            environ.update(CONTENT_LENGTH=str(len(data)), CONTENT_TYPE="application/json")
        if token:
            environ["HTTP_AUTHORIZATION"] = f"Bearer {token}"
        headers = []
        result = self.app(environ, lambda status, response_headers: headers.extend([status, response_headers]))
        try:
            body = b"".join(result)
        finally:
            result.close()
        return int(headers[0].split()[0]), json.loads(body) if body else None

    def admin(self, action, **attributes):
        output = io.StringIO()
        with redirect_stdout(output):
            moderation(argparse.Namespace(database=self.db, action=action, **attributes))
        return json.loads(output.getvalue()) if action == "queue" else None

    def test_directory_and_required_verification(self):
        status, directory = self.request("GET", "/v1/directory")
        self.assertEqual(status, 200)
        self.assertTrue(directory["reviewsEnabled"])
        self.assertEqual(directory["shops"][0]["walkMinutes"], 8)
        self.assertEqual(directory["shops"][0]["deals"][0]["offers"][1]["platform"], "douyin")
        self.assertEqual(self.request("PUT", "/v1/shops/pool/my-review", self.review)[0], 401)
        self.assertEqual(self.request(
            "PUT", "/v1/shops/pool/my-review", self.review, "80b90883-b018-40a0-b38d-a89578bf5cbd"
        )[0], 401)
        self.app = validator(create_app(self.catalog, self.db))
        self.assertFalse(self.request("GET", "/v1/directory")[1]["reviewsEnabled"])
        self.assertEqual(self.request("PUT", "/v1/shops/pool/my-review", self.review, self.token)[0], 403)

    def test_review_lifecycle_and_report(self):
        own_path, public_path = "/v1/shops/pool/my-review", "/v1/shops/pool/reviews"
        self.assertEqual(self.request("PUT", own_path, self.review, self.token)[0], 204)
        own = self.request("GET", own_path, token=self.token)[1]["review"]
        self.assertEqual(own["status"], "pending")
        self.assertEqual(self.request("GET", own_path, token=self.second_token)[1]["review"], None)
        self.assertEqual(self.request("GET", public_path)[1]["reviews"], [])
        self.assertEqual(self.request("GET", "/v1/directory")[1]["shops"][0]["reviewCount"], 0)
        self.admin("approve", id=own["id"])
        public = self.request("GET", public_path)[1]["reviews"][0]
        self.assertEqual(public["text"], self.review["text"])
        self.assertEqual(set(public), {"id", "text", "paidYuan", "nickname", "postedOn"})
        self.assertEqual(self.request("GET", "/v1/directory")[1]["shops"][0]["reviewCount"], 1)
        self.assertEqual(self.request("POST", f"/v1/reviews/{public['id']}/reports", {"reason": "虚假评价"})[0], 204)
        self.assertEqual(self.request(
            "POST", "/v1/shops/pool/corrections", {"details": "营业时间更新"}
        )[0], 204)
        reports = self.admin("queue")["openReports"]
        self.assertEqual(len(reports), 2)
        self.assertEqual(reports[0]["current_review"], self.review["text"])
        self.admin("resolve-report", id=reports[0]["id"])
        self.assertEqual(len(self.admin("queue")["openReports"]), 1)
        self.assertEqual(self.request("PUT", own_path, {"text": "已补充体验"}, self.token)[0], 204)
        self.assertEqual(self.request("GET", public_path)[1]["reviews"], [])
        edited = self.request("GET", own_path, token=self.token)[1]["review"]
        self.assertNotEqual(own["id"], edited["id"])
        self.admin("reject", id=edited["id"])
        self.assertEqual(self.request("GET", own_path, token=self.token)[1]["review"]["status"], "rejected")
        self.assertEqual(self.request("DELETE", own_path, token=self.token)[0], 204)
        self.assertIsNone(self.request("GET", own_path, token=self.token)[1]["review"])

    def test_nickname_approval_and_account_revocation(self):
        url = "/v1/profile"
        default = self.request("GET", url, token=self.token)[1]["nickname"]
        for denied in ("官方客服", "13512345678", "admin123"):
            self.assertEqual(self.request("PUT", url, {"nickname": denied}, self.token)[0], 400)
        self.assertEqual(self.request("PUT", url, {"nickname": "纸鸢128"}, self.token)[1], {
            "nickname": default, "pendingNickname": "纸鸢128",
        })
        request = self.admin("queue")["pendingNicknames"][0]
        self.admin("approve-nickname", account_id=request["account_id"], nickname="纸鸢128")
        self.assertEqual(self.request("GET", url, token=self.token)[1]["nickname"], "纸鸢128")
        new_token = issue_verified_access(self.db, "random_test_id_of_member_a")
        self.assertEqual(self.request("GET", url, token=self.token)[0], 401)
        self.assertEqual(self.request("GET", url, token=new_token)[1]["nickname"], "纸鸢128")
        self.assertEqual(self.request("PUT", "/v1/shops/pool/my-review", self.review, new_token)[0], 204)
        review_id = self.admin("queue")["pendingReviews"][0]["public_id"]
        self.admin("approve", id=review_id)
        self.assertEqual(self.request("DELETE", url, token=new_token)[0], 204)
        self.assertEqual(self.request("GET", url, token=new_token)[0], 401)
        self.assertEqual(self.request("GET", "/v1/directory")[1]["shops"][0]["reviewCount"], 0)

    def test_legacy_reviews_remain_private_and_pagination_is_stable(self):
        with database_connection(self.db, write=True) as conn:
            conn.execute("CREATE TABLE reviews (text TEXT)")
            conn.execute("INSERT INTO reviews VALUES ('legacy review')")
        self.assertEqual(self.request("GET", "/v1/shops/pool/reviews")[1]["reviews"], [])
        with database_connection(self.db, write=True) as conn:
            for index in range(1, 32):
                conn.execute(
                    "INSERT INTO guide_accounts (id, member_ref, token_hash, nickname) VALUES (?, ?, ?, ?)",
                    (index + 100, f"member_{index}", f"test_hash_{index}", f"昵称{index}"),
                )
                conn.execute("""
                    INSERT INTO guide_reviews VALUES (?, 'pool', ?, 'test', '', 1700000000, 'public')
                """, (f"{index:032x}", index + 100))
        first = self.request("GET", "/v1/shops/pool/reviews")[1]
        second = self.request("GET", f"/v1/shops/pool/reviews?before={first['nextCursor']}")[1]
        self.assertEqual(len(first["reviews"]), 30)
        self.assertEqual(len(second["reviews"]), 1)
        self.assertNotIn(second["reviews"][0], first["reviews"])
        self.assertIsNone(second["nextCursor"])

    def test_invalid_link_price_range_and_report_limit(self):
        data = json.loads(self.catalog.read_text(encoding="utf-8"))
        offer = data["shops"][0]["deals"][0]["offers"][0]
        for invalid in ("https://meituan.com.evil.example/", "https://bad.example@meituan.com/", "http://meituan.com/"):
            offer["url"] = invalid
            self.catalog.write_text(json.dumps(data), encoding="utf-8")
            with self.assertRaises(ValueError):
                load_catalog(self.catalog)
        offer.update(url="https://www.meituan.com/", priceYuan="23.50")
        self.catalog.write_text(json.dumps(data), encoding="utf-8")
        with self.assertRaises(ValueError):
            load_catalog(self.catalog)
        for _ in range(20):
            self.assertEqual(self.request("POST", "/v1/shops/pool/corrections", {"details": "需核对店名"})[0], 204)
        self.assertEqual(self.request("POST", "/v1/shops/pool/corrections", {"details": "超过上限"})[0], 429)

    def test_admin_upload_hot_reload_metrics_and_promotion_expiry(self):
        admin_token = "super-secret-admin-token-123456"
        media_dir = Path(self.catalog).parent / "media"
        admin_app = validator(create_app(
            self.catalog,
            self.db,
            reviews_enabled=True,
            media_dir=media_dir,
            admin_token=admin_token,
        ))

        def call(method, path, body=None, token=None, raw_bytes=None, content_type="application/json"):
            if raw_bytes is not None:
                data = raw_bytes
            else:
                data = json.dumps(body).encode("utf-8") if body is not None else b""
            path_part, _, query = path.partition("?")
            environ = {
                "REQUEST_METHOD": method,
                "SCRIPT_NAME": "",
                "PATH_INFO": path_part,
                "QUERY_STRING": query,
                "SERVER_NAME": "127.0.0.1",
                "SERVER_PORT": "8091",
                "REMOTE_ADDR": "127.0.0.1",
                "CONTENT_LENGTH": str(len(data)),
                "CONTENT_TYPE": content_type,
                "wsgi.version": (1, 0),
                "wsgi.url_scheme": "http",
                "wsgi.input": io.BytesIO(data),
                "wsgi.errors": io.StringIO(),
                "wsgi.multithread": False,
                "wsgi.multiprocess": False,
                "wsgi.run_once": False,
            }
            if token:
                environ["HTTP_AUTHORIZATION"] = f"Bearer {token}"
            headers = []
            chunks = admin_app(environ, lambda s, h: headers.extend([s, h]))
            try:
                raw = b"".join(chunks)
            finally:
                if hasattr(chunks, "close"):
                    chunks.close()
            return int(headers[0].split()[0]), raw

        # 未带管理员口令应拒绝
        self.assertEqual(call("GET", "/admin/api/catalog")[0], 401)
        # 上传合法 PNG 封面并可直接通过 /media/ 访问
        fake_png = b"\x89PNG\r\n\x1a\n" + b"\x00" * 32
        status, raw = call("POST", "/admin/api/upload", raw_bytes=fake_png, token=admin_token, content_type="image/png")
        self.assertEqual(status, 200)
        cover_url = json.loads(raw)["url"]
        self.assertTrue(cover_url.startswith("/media/") and cover_url.endswith(".png"))
        m_status, m_raw = call("GET", cover_url)
        self.assertEqual(m_status, 200)
        self.assertEqual(m_raw, fake_png)

        # 热更新录入新店（含专属福利与已过期推广）+ 设置招商联系方式
        self.assertEqual(call("PUT", "/admin/api/settings", {"merchantContact": "微信：xatu_ad"}, token=admin_token)[0], 200)
        shop_payload = {
            "id": "expired_ad",
            "name": "东门拼豆工坊",
            "category": "beads",
            "area": "东门",
            "walkFrom": "东门",
            "walkMinutes": 5,
            "averageYuan": "29",
            "adSlot": "featured",
            "promoted": True,
            "promotedUntil": "2020-01-01",
            "perk": "出示课表送100颗豆",
            "coverUrl": cover_url,
            "photos": [cover_url],
        }
        self.assertEqual(call("POST", "/admin/api/shops", shop_payload, token=admin_token)[0], 200)

        # 公开目录立即热生效，且过期推广自动恢复为非推广态
        d_status, d_raw = call("GET", "/v1/directory")
        self.assertEqual(d_status, 200)
        directory = json.loads(d_raw)
        self.assertEqual(directory["merchantContact"], "微信：xatu_ad")
        added = next(s for s in directory["shops"] if s["id"] == "expired_ad")
        self.assertFalse(added["promoted"])
        self.assertEqual(added["adSlot"], "none")
        self.assertEqual(added["perk"], "出示课表送100颗豆")
        self.assertEqual(added["coverUrl"], cover_url)

        # 效果统计：上报曝光/导航/亮屏福利，后台战报精确统计
        self.assertEqual(call("POST", "/v1/shops/expired_ad/event", {"event": "impression"})[0], 204)
        self.assertEqual(call("POST", "/v1/shops/expired_ad/event", {"event": "impression"})[0], 204)
        self.assertEqual(call("POST", "/v1/shops/expired_ad/event", {"event": "map"})[0], 204)
        self.assertEqual(call("POST", "/v1/shops/expired_ad/event", {"event": "perk"})[0], 204)
        s_status, s_raw = call("GET", "/admin/api/stats?days=30", token=admin_token)
        self.assertEqual(s_status, 200)
        stat_item = next(s for s in json.loads(s_raw)["shops"] if s["shopId"] == "expired_ad")
        self.assertEqual(stat_item["period"]["impression"], 2)
        self.assertEqual(stat_item["period"]["map"], 1)
        self.assertEqual(stat_item["period"]["perk"], 1)

        # 学生投稿校内食堂窗口 -> 后台一键通过并自动热上架到公开目录
        sub_status, _ = call("POST", "/v1/submissions", {
            "name": "未央一食堂二楼麻辣香锅",
            "category": "canteen",
            "area": "一食堂二楼",
            "averageYuan": "18",
            "recommendNote": "微辣很香，排骨和藕片必点",
        })
        self.assertEqual(sub_status, 204)
        q_status, q_raw = call("GET", "/admin/api/queue", token=admin_token)
        self.assertEqual(q_status, 200)
        pending_subs = json.loads(q_raw)["pendingSubmissions"]
        self.assertEqual(len(pending_subs), 1)
        self.assertEqual(pending_subs[0]["name"], "未央一食堂二楼麻辣香锅")
        app_status, app_raw = call("POST", "/admin/api/moderate", {
            "action": "approve-submission",
            "id": pending_subs[0]["id"],
        }, token=admin_token)
        self.assertEqual(app_status, 200)
        new_shop_id = json.loads(app_raw)["shop"]["id"]
        d2_status, d2_raw = call("GET", "/v1/directory")
        self.assertEqual(d2_status, 200)
        self.assertTrue(any(s["id"] == new_shop_id and s["category"] == "canteen" for s in json.loads(d2_raw)["shops"]))


if __name__ == "__main__":
    unittest.main()
