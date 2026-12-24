"""Tests isolés. Aucun accès aux dépôts GitHub ni à la clé privée."""

import http.client
import json
import tempfile
import threading
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

import catalog as c
import server as s

NEWS = dict(
    id=1,
    titre="Début",
    description="Test",
    categorie="Annonce",
    publicationDate="2026-10-19",
    imageUrl="",
    url="https://example.com/",
)
PACK = dict(
    id=1,
    name="Exemple",
    minecraftVersion="1.20.1",
    modpackVersion="1.0",
    modLoader="VANILLA",
    loaderVersion=None,
    imagePath="",
    downloadUrl="",
    sha256="",
)


class Studio(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        home = Path(tmp.name)
        for obj, key, value in [
            (s, "HOME", home),
            (c, "HOME", home),
            (s, "STATE", home / "test.json"),
            (s, "ASSETS", home / "assets"),
            (c, "REMOTE", str(home / "remote.git")),
        ]:
            p = patch.object(obj, key, value)
            p.start()
            self.addCleanup(p.stop)
        s.ASSETS.mkdir()
        self.state = s.state()
        self.state["data"] = {
            "news": {"rows": [NEWS.copy()], "last": 1},
            "instances": {"rows": [PACK.copy()], "last": 1},
        }

    def origin(self):
        c.git(s.HOME, "init", "--bare", "--initial-branch=main", "remote.git")
        local = s.HOME / "fixture"
        local.mkdir()
        c.git(local, "init", "--initial-branch=main")
        c.write(local / c.FILES["news"], [NEWS])
        c.write(local / c.FILES["instances"], [PACK])
        c.write(local / c.COUNTERS["news"], {"lastId": 1})
        c.git(local, "add", ".")
        c.git(local, "commit", "-m", "fixture")
        c.git(local, "push", c.REMOTE, "HEAD:main")

    def test_article_link_uses_assigned_id(self):
        self.origin()
        news = NEWS.copy()
        del news["url"]
        s.edit(self.state, "save", dict(kind="news", id=0, row=news))
        s.edit(self.state, "save", dict(kind="news", id=0, row=dict(news, url="  ")))
        base = "https://ethemkalayci.github.io/cookie-core-data/news/article.html?id="
        for ident in (2, 3):
            draft = self.state["drafts"][f"news-{ident}"]
            self.assertEqual(draft["row"]["url"], base + str(ident))
        s.edit(self.state, "publish", dict(kind="news", id=2, approved="news-2"))
        self.assertEqual(c.fetch()["news"]["rows"][-1]["url"], base + "2")

    def test_article_link_override_and_reset(self):
        row = dict(NEWS, titre="Modification")

        def edit(link):
            s.edit(self.state, "save", dict(kind="news", id=1, row=dict(row, url=link)))
            return self.state["drafts"]["news-1"]["row"]["url"]

        self.assertEqual(edit(NEWS["url"]), NEWS["url"])
        self.assertEqual(edit("https://example.org/a"), "https://example.org/a")
        self.assertEqual(edit(""), s.ARTICLE_BASE + "1")
        with self.assertRaises(ValueError):
            edit("http://example.org/")

    def test_create_hide_restore_and_conflict(self):
        self.origin()
        param = dict(kind="news", id=0, row={**NEWS, "titre": "Été"})
        s.edit(self.state, "save", param)
        self.assertEqual(len(c.fetch()["news"]["rows"]), 1)
        send = dict(kind="news", id=2, approved="news-2")
        s.edit(self.state, "publish", send)
        self.assertEqual(c.fetch()["news"]["last"], 2)
        s.edit(self.state, "hide", send)
        s.edit(self.state, "publish", send)
        self.assertFalse(c.fetch()["news"]["rows"][1]["visible"])
        s.edit(self.state, "save", dict(**send, row=dict(param["row"], titre="Été modifié")))
        s.edit(self.state, "publish", send)
        self.assertFalse(c.fetch()["news"]["rows"][1]["visible"])
        s.edit(self.state, "unhide", send)
        s.edit(self.state, "publish", send)
        self.assertTrue(c.fetch()["news"]["rows"][1]["visible"])
        self.assertEqual(c.fetch()["news"]["rows"][1]["titre"], "Été modifié")
        s.edit(self.state, "hide", send)
        self.state["data"]["news"]["last"] = 4
        with self.assertRaises(ValueError):
            s.edit(self.state, "publish", send)
        self.assertEqual(c.fetch()["news"]["last"], 2)

    def test_pack_picture_and_counter(self):
        self.origin()
        name = c.sha(c.ROOT / "src/main/resources/images/logo/logo-core.png") + ".png"
        (s.ASSETS / name).write_bytes(
            (c.ROOT / "src/main/resources/images/logo/logo-core.png").read_bytes()
        )
        s.edit(
            self.state,
            "save",
            dict(
                kind="instances",
                id=0,
                row={
                    **PACK,
                    "name": "Vanilla",
                    "downloadUrl": "https://example.org/export.zip",
                    "sha256": "a" * 64,
                },
                picture=name,
            ),
        )
        s.edit(
            self.state, "publish", dict(kind="instances", id=2, approved="instances-2")
        )
        self.assertTrue(c.fetch()["instances"]["rows"][1]["imagePath"].endswith(name))
        self.assertEqual(c.fetch()["instances"]["last"], 2)

        send = dict(kind="instances", id=2, approved="instances-2")
        for op, visible in (("hide", False), ("unhide", True)):
            s.edit(self.state, op, send)
            s.edit(self.state, "publish", send)
            row = c.fetch()["instances"]["rows"][1]
            self.assertEqual(row["visible"], visible)
            self.assertTrue(row["imagePath"].endswith(name))

    def test_empty_pack_kept_as_draft(self):
        s.edit(self.state, "save", dict(kind="instances", id=0, row=PACK))
        with (
            patch.object(c, "checkout") as checkout,
            self.assertRaisesRegex(ValueError, "sans archive"),
        ):
            s.edit(
                self.state,
                "publish",
                dict(kind="instances", id=2, approved="instances-2"),
            )
        checkout.assert_not_called()
        self.assertIn("instances-2", self.state["drafts"])

    def test_repair_missing_download_without_version_bump(self):
        self.origin()
        row = dict(PACK, downloadUrl="https://example.org/pack.zip", sha256="b" * 64)
        s.edit(self.state, "save", dict(kind="instances", id=1, row=row))
        s.edit(
            self.state, "publish", dict(kind="instances", id=1, approved="instances-1")
        )
        self.assertEqual(c.fetch()["instances"]["rows"], [dict(row, visible=True, description="")])
        with self.assertRaisesRegex(ValueError, "version du modpack"):
            s.edit(
                self.state,
                "save",
                dict(kind="instances", id=1, row=dict(row, sha256="c" * 64)),
            )

    def test_discord_picture_survives_other_changes(self):
        self.origin()
        row = dict(PACK, downloadUrl="https://example.org/pack.zip", sha256="b" * 64)
        send = dict(kind="instances", id=1, approved="instances-1")

        def save(**changes):
            s.edit(self.state, "save", dict(kind="instances", id=1, row=dict(row, **changes)))

        def published():
            s.edit(self.state, "publish", send)
            return c.fetch()["instances"]["rows"][0]

        save(discordAssetKey=" goose world ")
        save(name="Brouillon")
        self.assertEqual(published()["discordAssetKey"], "goose world")
        save(name="Nouveau nom")
        self.assertEqual(published()["discordAssetKey"], "goose world")
        for op in ("hide", "unhide"):
            s.edit(self.state, op, send)
            self.assertEqual(published()["discordAssetKey"], "goose world")
        save(discordAssetKey="")
        self.assertNotIn("discordAssetKey", published())
        for key in ("https://example.org/a.png", "é", "a" * 65):
            with self.assertRaisesRegex(ValueError, "Image Discord"):
                save(discordAssetKey=key)

    def test_validation(self):
        for row in [
            dict(NEWS, url="file:///C:/"),
            dict(NEWS, publicationDate="2026-02-31"),
            dict(NEWS, imageUrl="https://example.com/file"),
        ]:
            with self.assertRaises(ValueError):
                c.validate("news", row)
        for row in [
            dict(PACK, modLoader="FORGE"),
            dict(PACK, downloadUrl="https://example.com/pack.zip"),
        ]:
            with self.assertRaises(ValueError):
                c.validate("instances", row)
        for value in ["../../1", "1.0.196-beta", "1.0.65536", "1.0.0197"]:
            with self.assertRaises(ValueError):
                s.version(value)

    def test_pack(self):
        for extra in [
            "",
            "../bad",
            "minecraft/saves/data",
            "accounts.json",
            "minecraft/config/resourceful-config-web.json",
        ]:
            path = s.HOME / "test.zip"
            with zipfile.ZipFile(path, "w") as z:
                z.writestr("instance.cfg", "InstanceType=OneSix")
                z.writestr(
                    "mmc-pack.json",
                    json.dumps(
                        dict(components=[dict(uid="net.minecraft", version="1.20.1")])
                    ),
                )
                if extra:
                    z.writestr(extra, "data")
            if extra:
                with self.assertRaises(ValueError):
                    c.pack_info(path)
            else:
                self.assertEqual(c.pack_info(path)["modLoader"], "VANILLA")

    def test_zip_publish_mock(self):
        path = s.HOME / "fixture.zip"
        path.write_bytes(b"fixture")
        digest = c.sha(path)
        tag, url = c.artifact(digest)
        calls = []

        def github(host, endpoint, method, body, auth):
            calls.append(method)
            if method == "GET":
                return [] if "?" in endpoint else None
            if host == "uploads.github.com":
                self.assertEqual(body.read(), b"fixture")
                return dict(browser_download_url=url, digest="sha256:" + digest)
            if method == "PATCH":
                self.assertFalse(body["draft"])
                return {}
            self.assertTrue(body["draft"])
            self.assertEqual(body["tag_name"], tag)
            return dict(id=1, draft=True, assets=[])

        with (
            patch.object(c, "github", github),
            patch.object(c.subprocess, "run") as git,
        ):
            git.return_value.stdout = b"password=fixture\n"
            c.publish_zip(path, digest)
            self.assertEqual(calls, ["GET", "GET", "POST", "POST", "PATCH"])
            path.write_bytes(b"changed")
            with self.assertRaises(ValueError):
                c.publish_zip(path, digest)

    def test_stages(self):
        r = dict(stage="ready", hash="a" * 64, version="1.0.197", previous="1.0.196")
        self.state["release"] = r
        with (
            patch.object(s, "candidate", return_value=s.HOME),
            patch.object(s, "launch_ps", return_value=True) as calls,
            patch.object(s, "latest", return_value=r["previous"]),
        ):
            with self.assertRaises(ValueError):
                s.update(self.state, "sign", dict(approved="différent"))
            with self.assertRaises(ValueError):
                s.update(self.state, "send", dict(approved=r["hash"]))
            calls.assert_not_called()
            s.update(self.state, "sign", dict(approved=r["hash"]))
            s.update(self.state, "send", dict(approved=r["hash"], notes="Été"))
            self.assertEqual(r["stage"], "published")
            self.assertEqual(calls.call_count, 2)

    def test_session(self):
        app = s.start()
        self.addCleanup(app.server_close)
        threading.Thread(target=app.serve_forever, daemon=True).start()
        self.addCleanup(app.shutdown)
        for origin, token, code in [
            ("https://example.com", s.TOKEN, 403),
            ("http://" + app.host, "", 403),
            ("http://" + app.host, s.TOKEN, 200),
        ]:
            conn = http.client.HTTPConnection(app.host)
            conn.request(
                "POST", "/api", '{"op":"state"}', {"Origin": origin, "X-Admin": token}
            )
            result = conn.getresponse()
            self.assertEqual(result.status, code)
            self.assertNotIn(s.TOKEN.encode(), result.read())
            conn.close()


if __name__ == "__main__":
    unittest.main()
