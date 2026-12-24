"""Console Cookie Core réservée au compte Windows local."""

import datetime
import http.server
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import webbrowser
from pathlib import Path

import catalog as c

HERE = Path(__file__).resolve().parent
ROOT, HOME = c.ROOT, c.HOME
ARTICLE_BASE = c.PAGES + "news/article.html?id="
TOKEN = secrets.token_urlsafe(32)
LOCK = threading.Lock()
BUSY = ""
LAST = time.monotonic()
STATE = HOME / "studio.json"
ASSETS = HOME / "assets"
STATUS = {"message": "", "error": False}
FILES = {
    "/": ("index.html", "text/html"),
    "/app.js": ("app.js", "text/javascript"),
    "/world.webp": ("world.webp", "image/webp"),
    "/style.css": ("style.css", "text/css"),
}
ENV = c.ENV.copy()
ENV["JAVA_HOME"] = str(Path.home() / ".jdks/temurin-25.0.5")
PS = shutil.which("pwsh")
if not PS:
    options = [Path(os.environ["ProgramFiles"]) / "PowerShell/7/pwsh.exe"]
    if (HOME / "powershell.txt").exists():
        options.append(Path((HOME / "powershell.txt").read_text().strip()))
    PS = next((str(p) for p in options if p.is_file()), None)
if PS:
    ENV["PATH"] = str(Path(PS).parent) + os.pathsep + ENV["PATH"]


def state():
    if STATE.exists():
        return c.read(STATE)
    return dict(
        data={}, drafts={}, hidden={}, history=[], release={}, latest="", revision=0
    )


def save(s, action=""):
    if action:
        s["history"] = [
            dict(time=datetime.datetime.now().strftime("%d/%m/%Y · %H:%M"), text=action)
        ] + s["history"][:29]
    s["revision"] += 1
    c.write(STATE, s)


def version(v):
    c.require(
        isinstance(v, str)
        and re.fullmatch(
            r"[1-9]\d{0,2}\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,4})", v, re.ASCII
        ),
        "Version attendue au format 1.0.197.",
    )
    parts = tuple(map(int, v.split(".")))
    c.require(
        all(n <= k for n, k in zip(parts, (255, 255, 65535))),
        "Version hors limites Windows.",
    )
    return parts


def latest():
    rel = c.github("api.github.com", "/repos/ethemkalayci/cookie-core/releases/latest")
    v = rel["tag_name"].removeprefix("v")
    version(v)
    c.require(
        any(a["name"] == f"CookieCore-Setup-{v}-x64.exe" for a in rel["assets"]),
        "Version GitHub incomplète.",
    )
    return v


def sync(s):
    errors = []
    try:
        s["latest"] = latest()
    except Exception:
        errors.append("Version GitHub inaccessible.")
    try:
        s["data"] = c.fetch()
        s["synced"] = datetime.datetime.now().strftime("%d/%m/%Y à %H:%M")
    except Exception:
        errors.append("Catalogue indisponible. Vérifie la connexion et Git.")
    save(s)
    c.require(not errors, " ".join(errors))


def candidate(item):
    path = (ROOT / item["path"]).resolve()
    v = item["version"]
    version(v)
    c.require(
        path.is_relative_to((ROOT / "build").resolve()) and path.name == "windows-" + v,
        "Dossier de version incorrect.",
    )
    file = path / f"CookieCore-Setup-{v}-x64.exe"
    report = c.read(path / "build-report.json")
    c.require(
        report["Version"] == v
        and report["SHA256"].lower() == c.sha(file) == item["hash"]
        and report["TrustAnchorSHA256"].lower()
        == c.sha(ROOT / "tools/distribution/production-public.der"),
        "Le candidat ou la clé a changé. Refaire la compilation.",
    )
    return path


def launch_ps(name, args):
    c.require(PS and Path(PS).is_file(), "PowerShell 7.4 ou ultérieur est requis.")
    with (HOME / "operation.log").open("wb") as log:
        proc = subprocess.run(
            [PS, "-NoProfile", "-NonInteractive", "-File", str(ROOT / name), *args],
            cwd=ROOT,
            env=ENV,
            stdout=log,
            stderr=subprocess.STDOUT,
            creationflags=c.HIDDEN,
        )
    return proc.returncode == 0


def update(s, op, p):
    r = s["release"]
    if op == "build":
        v = p["version"].strip()
        prev = latest()
        c.require(
            version(v) > version(prev), "Choisis une version supérieure à " + prev + "."
        )
        s["latest"] = prev
        pattern = f"Update-{v}-*/build/candidate-{v}-*/windows-{v}"
        root = ROOT / "build"
        before = set(root.glob(pattern))
        ok = launch_ps("Preparer-Update.ps1", ["-Version", v])
        found = list(set(root.glob(pattern)) - before)
        c.require(
            len(found) == 1 and (found[0] / "build-report.json").exists(),
            "Compilation interrompue. Consulte le journal.",
        )
        path = found[0]
        native = path.parent / "smoke/native/native-result.txt"
        result = native.read_text(encoding="utf-8") if native.exists() else ""
        c.require(
            (ok and result.startswith("PASS:")) or result.startswith("BLOCKED:"),
            "Les tests ont échoué. Consulte le journal.",
        )
        r = dict(
            version=v,
            previous=prev,
            path=str(path.relative_to(ROOT)),
            hash=c.read(path / "build-report.json")["SHA256"].lower(),
            stage="ready",
            blocked=not ok,
            notes=p.get("notes", "").strip(),
        )
        candidate(r)
        s["release"] = r
        save(s, "Version " + v + " préparée pour les tests")
        return
    path = candidate(r)
    if op == "folder":
        os.startfile(path)
        return
    args = [
        "-Candidate",
        str(path),
        "-Previous",
        r["previous"],
        "-ApprovedSetupSHA256",
        r["hash"],
    ]
    if op == "sign":
        if "notes" in p:
            r["notes"] = p["notes"].strip()
        c.require(
            r["stage"] == "ready" and p.get("approved") == r["hash"],
            "Test et empreinte à confirmer.",
        )
        c.require(
            launch_ps("Signer-Update.ps1", args),
            "Signature interrompue. Consulte le journal.",
        )
        r["stage"] = "signed"
        save(s, "Version " + r["version"] + " signée")
    elif op == "send":
        c.require(
            r["stage"] == "signed" and p.get("approved") == r["hash"],
            "Signature à vérifier.",
        )
        notes = p["notes"].strip()
        c.require(
            0 < len(notes) < 8000 and not notes.startswith("-"),
            "Ajoute des notes de version valides.",
        )
        c.require(
            latest() == r["previous"],
            "Une autre version est sortie. Actualise le panneau.",
        )
        c.require(
            launch_ps("Publier-Update.ps1", args + ["-Notes", notes, "-Publish"]),
            "Publication interrompue. Consulte le journal et vérifie GitHub.",
        )
        r.update(stage="published", notes=notes)
        s["latest"] = r["version"]
        save(s, "Version " + r["version"] + " publiée sur GitHub")
    elif op == "verify":
        c.require(r["stage"] in ("published", "verified"), "Publication requise.")
        with (HOME / "operation.log").open("wb") as log:
            result = subprocess.run(
                [
                    str(Path(ENV["JAVA_HOME"]) / "bin/java.exe"),
                    "-cp",
                    str(path / "image" / ("CookieCore-" + r["version"]) / "app/*"),
                    "tools/distribution/CheckPublishedUpdate.java",
                    r["previous"],
                    r["version"],
                    "tools/distribution/production-public.der",
                ],
                cwd=ROOT,
                creationflags=c.HIDDEN,
                stdout=log,
                stderr=subprocess.STDOUT,
            )
        c.require(
            result.returncode == 0,
            "Canal non vérifié. Réessaie dans quelques minutes et consulte le journal.",
        )
        r["stage"] = "verified"
        save(s, "Téléchargement et signature vérifiés • " + r["version"])
    else:
        raise ValueError("Action inconnue.")


def edit(s, op, p):
    kind = p["kind"]
    c.require(kind in c.KINDS and kind in s["data"], "Synchronisation nécessaire.")
    group = s["data"][kind]
    ident = p.get("id")
    c.require(type(ident) is int and ident >= 0, "Identifiant invalide.")
    if not ident:
        c.require(op == "save", "Fiche absente.")
        ident = (
            max(
                [group["last"]]
                + [d["row"]["id"] for d in s["drafts"].values() if d["kind"] == kind]
            )
            + 1
        )
    key = f"{kind}-{ident}"
    remote = next((x for x in group["rows"] if x["id"] == ident), None)
    draft = s["drafts"].get(key)
    hidden = s["hidden"].get(key)
    if op == "discard":
        s["drafts"].pop(key)
        save(s)
        return
    if op == "forget":
        c.require(hidden and not remote and not draft, "Fiche non masquée.")
        del s["hidden"][key]
        save(s, "Copie locale supprimée • " + key)
        return
    if op == "publish":
        c.require(draft and p.get("approved") == key, "Brouillon à confirmer.")
        s["data"][kind] = c.publish(kind, group, draft)
        s["hidden"].pop(key, None)
        del s["drafts"][key]
        save(s, ("Masquage" if draft["hide"] else "Publication") + " • " + key)
        return
    if op == "unhide":
        source = remote or (hidden and hidden["row"])
        c.require(source and not draft and (not remote or not remote.get("visible", True)), "Fiche non masquée.")
        draft = dict(kind=kind, row=dict(source, visible=True), hide=False, original=remote, restore=not remote)
    elif op == "hide":
        c.require(remote and not draft, "Annule d’abord le brouillon.")
        draft = dict(kind=kind, row=dict(remote, visible=False), hide=True, original=remote)
    elif op == "save":
        original = draft["original"] if draft else remote
        c.require(original == remote, "Version distante modifiée. Recrée le brouillon.")
        fields = (
            ("titre", "description", "imageUrl", "categorie", "publicationDate", "url")
            if kind == "news"
            else (
                "name",
                "description",
                "minecraftVersion",
                "modLoader",
                "loaderVersion",
                "modpackVersion",
                "downloadUrl",
                "sha256",
                "imagePath",
            )
        )
        r = {
            **(original or {}),
            **{
                k: v
                for k, v in (draft["row"] if draft else {}).items()
                if k == "discordAssetKey"
            },
            "id": ident,
            "visible": (draft["row"] if draft else original or {}).get("visible", not bool(hidden)),
            **{k: (p["row"].get(k) or "").strip() for k in fields},
        }
        # Optional: absent means the Cookie Core logo. Forms without it keep the value.
        if kind == "instances" and "discordAssetKey" in p["row"]:
            r.pop("discordAssetKey", None)
            asset = (p["row"]["discordAssetKey"] or "").strip()
            if asset:
                r["discordAssetKey"] = asset
        if kind == "news" and not r["url"]:
            r["url"] = ARTICLE_BASE + str(ident)
        if r.get("modLoader") == "VANILLA":
            r["loaderVersion"] = None
        draft = dict(
            kind=kind, row=r, original=original, hide=False, restore=bool(hidden)
        )
        picture = p.get("picture")
        if picture:
            c.require(
                re.fullmatch(r"[a-f0-9]{64}\.(png|jpg)", picture)
                and (ASSETS / picture).is_file(),
                "Image locale manquante.",
            )
            r["imageUrl" if kind == "news" else "imagePath"] = (
                c.PAGES + kind + "/images/" + picture
            )
            draft["picture"] = picture
        archive = p.get("archive")
        if kind == "instances" and archive:
            c.require(re.fullmatch(r"[a-f0-9]{64}\.zip", archive), "ZIP incorrect.")
            info = c.pack_info(ASSETS / archive)
            r.update(info, downloadUrl=c.artifact(info["sha256"])[1])
            draft["archive"] = archive
        c.validate(kind, r)
        if (
            original
            and kind == "instances"
            and original.get("downloadUrl")
            and (
                r["sha256"] != original["sha256"]
                or r["downloadUrl"] != original["downloadUrl"]
            )
        ):
            c.require(
                r["modpackVersion"] != original["modpackVersion"],
                "Change la version du modpack pour ce nouvel export.",
            )
        c.require(r != original, "Aucune modification à enregistrer.")
    else:
        raise ValueError("Commande inconnue.")
    s["drafts"][key] = draft
    save(s, "Brouillon enregistré • " + key)


def run(op, p):
    global BUSY
    try:
        s = state()
        c.require(p.get("revision") == s["revision"], "État modifié. Recharge la page.")
        if op == "sync":
            sync(s)
        elif op == "logs":
            os.startfile(HOME / "operation.log")
        elif op in ("build", "sign", "send", "verify", "folder"):
            update(s, op, p)
        else:
            edit(s, op, p)
        STATUS.update(
            message={
                "sync": "Synchronisation terminée",
                "publish": "Catalogue envoyé sur GitHub",
                "send": "Version publiée",
                "build": "Compilation terminée, vérifie le résultat",
                "sign": "Version signée",
                "verify": "Canal vérifié",
                "save": "Brouillon enregistré",
            }.get(op, "Opération terminée"),
            error=False,
        )
    except Exception as e:
        STATUS.update(
            message=str(e)
            if type(e) == ValueError
            else "Opération interrompue • "
            + type(e).__name__
            + ". Vérifie les fichiers et la connexion.",
            error=True,
        )
    finally:
        BUSY = ""
        LOCK.release()


def upload(stream, size, kind):
    c.require(
        kind in ("zip", "image")
        and 0 < size < (2 * 1024**3 if kind == "zip" else 5 * 1024**2),
        "Fichier trop volumineux ou vide.",
    )
    with tempfile.NamedTemporaryFile(dir=ASSETS, delete=False) as f:
        path = Path(f.name)
        try:
            while size:
                part = stream.read(min(size, 1024 * 1024))
                c.require(part, "Transfert incomplet.")
                f.write(part)
                size -= len(part)
            f.close()
            if kind == "zip":
                info = c.pack_info(path)
                name = info["sha256"] + ".zip"
            else:
                data = path.read_bytes()
                c.require(
                    data.startswith((b"\x89PNG\r\n\x1a\n", b"\xff\xd8\xff")),
                    "Image PNG ou JPEG requise.",
                )
                name = c.sha(path) + (".png" if data.startswith(b"\x89") else ".jpg")
                info = {}
            path.replace(ASSETS / name)
            return dict(name=name, info=info)
        finally:
            f.close()
            path.unlink(missing_ok=True)


class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, code, body, mime="application/json"):
        if not isinstance(body, bytes):
            body = json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Referrer-Policy", "no-referrer")
        self.send_header(
            "Content-Security-Policy",
            "default-src 'self'; img-src 'self' https://ethemkalayci.github.io; frame-ancestors 'none'; base-uri 'none'; form-action 'none'; object-src 'none'",
        )
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.headers.get("Host") != self.server.host:
            return self.reply(403, {})
        if self.path in FILES:
            name, mime = FILES[self.path]
            if mime.startswith("text/"):
                mime += "; charset=utf-8"
            return self.reply(200, (HERE / name).read_bytes(), mime)
        if self.path == "/logo.png":
            return self.reply(
                200,
                (ROOT / "src/main/resources/images/logo/logo-core.png").read_bytes(),
                "image/png",
            )
        if re.fullmatch(r"/image/[0-9a-f]{64}\.(png|jpg)", self.path):
            file = ASSETS / self.path.split("/")[-1]
            if file.is_file():
                return self.reply(
                    200,
                    file.read_bytes(),
                    "image/png" if file.suffix == ".png" else "image/jpeg",
                )
        self.reply(404, {})

    def do_POST(self):
        global BUSY, LAST
        if (
            self.headers.get("Host") != self.server.host
            or self.headers.get("Origin") != "http://" + self.server.host
            or not secrets.compare_digest(self.headers.get("X-Admin", ""), TOKEN)
        ):
            return self.reply(403, {"error": "Session invalide. Rouvre le panneau."})
        LAST = time.monotonic()
        try:
            size = int(self.headers.get("Content-Length", "-1"))
            if self.path in ("/zip", "/image"):
                return self.reply(200, upload(self.rfile, size, self.path[1:]))
            c.require(self.path == "/api" and 0 < size <= 100000, "Requête incorrecte.")
            p = json.loads(self.rfile.read(size))
            op = p["op"]
            if op == "state":
                return self.reply(
                    200,
                    dict(
                        **state(),
                        articleBase=ARTICLE_BASE,
                        busy=BUSY,
                        status=STATUS,
                        logs=(HOME / "operation.log").exists(),
                        signer=(
                            HOME.parent / "CookieCore-Signing/private.dpapi"
                        ).is_file(),
                        pwsh=bool(PS),
                    ),
                )
            c.require(
                op
                in (
                    "sync",
                    "save",
                    "publish",
                    "discard",
                    "hide",
                    "unhide",
                    "build",
                    "sign",
                    "send",
                    "verify",
                    "logs",
                    "folder",
                    "forget",
                ),
                "Action invalide.",
            )
            c.require(LOCK.acquire(False), "Une opération est déjà en cours.")
            BUSY = op
            threading.Thread(target=run, args=(op, p)).start()
            self.reply(202, {"accepted": True})
        except Exception as e:
            self.reply(
                400,
                {
                    "error": str(e)
                    if type(e) == ValueError
                    else "Fichier ou requête invalide."
                },
            )


def start():
    ASSETS.mkdir(parents=True, exist_ok=True)
    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    server.host = "127.0.0.1:" + str(server.server_port)
    server.timeout = 2
    return server


if __name__ == "__main__":
    import msvcrt

    HOME.mkdir(parents=True, exist_ok=True)
    with (HOME / "session.lock").open("a+b") as lock:
        lock.seek(0)
        try:
            msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
        except OSError:
            (HOME / "reopen").touch()
            sys.exit()
        app = start()

        def show():
            webbrowser.open("http://" + app.host + "/#" + TOKEN)

        show()
        while BUSY or time.monotonic() - LAST < 1200:
            app.handle_request()
            if (HOME / "reopen").exists():
                (HOME / "reopen").unlink()
                LAST = time.monotonic()
                show()
        app.server_close()
