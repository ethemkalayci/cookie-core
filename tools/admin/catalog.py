"""Données publiques du launcher et contrôle des exports Prism."""

import datetime
import hashlib
import http.client
import json
import os
import re
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parents[2]
HOME = Path(os.environ["LOCALAPPDATA"]) / "CookiesStudio" / "CookieCore-Admin"
REPO = "ethemkalayci/cookie-core-data"
REMOTE = f"https://github.com/{REPO}.git"
PAGES = "https://ethemkalayci.github.io/cookie-core-data/"
KINDS = ("news", "instances")
FILES = {"news": "news/news.json", "instances": "instances/instances.json"}
COUNTERS = {"news": "news/counter.json", "instances": "instances/counter.json"}
LOADERS = {
    "net.minecraftforge": "FORGE",
    "net.neoforged": "NEOFORGE",
    "net.fabricmc.fabric-loader": "FABRIC",
    "org.quiltmc.quilt-loader": "QUILT",
}
ENV = dict(os.environ, GIT_TERMINAL_PROMPT="0", GCM_INTERACTIVE="never")
HIDDEN = getattr(subprocess, "CREATE_NO_WINDOW", 0)


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sha(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(".tmp")
    tmp.write_text(
        json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    tmp.replace(path)


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def url(value):
    p = urlsplit(value)
    require(
        p.scheme == "https"
        and p.hostname
        and not p.username
        and not p.password
        and not re.search(r"%(?![0-9a-fA-F]{2})", value)
        and not re.search(r'[\s\\<>"\x00-\x1f]', value),
        "Adresse HTTPS valide requise.",
    )


def pack_info(path):
    with zipfile.ZipFile(path) as z:
        entries = z.infolist()
        require(
            0 < len(entries) <= 30000
            and sum(i.file_size for i in entries) <= 4 * 1024**3,
            "Limite du launcher dépassée (30 000 entrées ou 4 Gio décompressés).",
        )
        names = set()
        for item in entries:
            n = item.filename.lower().rstrip("/")
            require(
                n not in names
                and not set(n.split("/")) & {"", ".", ".."}
                and not re.search(r"[\\:\x00-\x1f]", n)
                and not item.flag_bits & 1
                and (item.external_attr >> 16) & 0o170000 != 0o120000,
                "Chemin ambigu, doublon, lien ou fichier chiffré dans le ZIP.",
            )
            names.add(n)
            require(
                not set(n.split("/"))
                & {
                    "accounts.json",
                    "launcher_profiles.json",
                    "launcher_accounts.json",
                    "prismlauncher.cfg",
                    "usercache.json",
                    "username-cache.json",
                    "player-volumes.properties",
                    "saves",
                    "screenshots",
                    "logs",
                    "crash-reports",
                    "resourceful-config-web.json",
                    "servers.dat",
                    "options.txt",
                    ".env",
                    "private.dpapi",
                }
                and ".cookiecore" not in n,
                f"Export refusé • {item.filename}. Retire ce fichier personnel de la copie puis réessaie.",
            )
        configs = [n for n in z.namelist() if n.split("/")[-1] == "mmc-pack.json"]
        require(
            len(configs) == 1, "Il faut un export Prism avec un seul mmc-pack.json."
        )
        prefix = configs[0][: -len("mmc-pack.json")]
        cfg = prefix + "instance.cfg"
        require(
            all(n.startswith(prefix) for n in z.namelist())
            and cfg in z.namelist()
            and max(z.getinfo(n).file_size for n in (cfg, configs[0])) <= 262144,
            "Export Prism incomplet.",
        )
        settings = z.read(cfg).decode("utf-8-sig")
        require(
            re.search(r"(?m)^InstanceType=OneSix\s*$", settings)
            and not re.search(
                r"(?mi)^(PreLaunchCommand|PostExitCommand|WrapperCommand)=[^\r\n]+",
                settings,
            ),
            "Instance OneSix requise, sans commande de lancement personnalisée.",
        )
        components = json.loads(z.read(configs[0]))["components"]
        versions = {x["uid"]: x.get("version") for x in components}
        mods = set(versions) & LOADERS.keys()
        require(
            versions.get("net.minecraft")
            and len(versions) == len(components)
            and len(mods) <= 1
            and not any("liteloader" in k for k in versions),
            "Composants Minecraft incompatibles.",
        )
        loader = next(iter(mods), None)
        require(not loader or versions[loader], "Version du loader manquante.")
        if loader:
            jars = [
                i
                for i in entries
                if i.filename.startswith(prefix)
                and re.fullmatch(
                    r"\.?minecraft/mods/[^/]+\.jar", i.filename[len(prefix) :], re.I
                )
            ]
            require(jars, "Aucun mod JAR dans le dossier mods.")
            for jar in jars:
                with (
                    z.open(jar) as source,
                    tempfile.SpooledTemporaryFile(max_size=8 * 1024**2) as copy,
                ):
                    shutil.copyfileobj(source, copy)
                    copy.seek(0)
                    with zipfile.ZipFile(copy) as mod:
                        require(mod.infolist(), "Mod JAR vide.")
        require(z.testzip() is None, "Archive corrompue.")
        return dict(
            minecraftVersion=versions["net.minecraft"],
            modLoader=LOADERS.get(loader, "VANILLA"),
            loaderVersion=versions.get(loader),
            sha256=sha(path),
        )


def validate(kind, r):
    require(
        kind in KINDS and type(r["id"]) is int and 0 < r["id"] <= 2147483647,
        "Identifiant invalide.",
    )
    for key in (
        ("titre", "categorie", "description", "url", "publicationDate")
        if kind == "news"
        else ("name", "minecraftVersion", "modpackVersion", "modLoader")
    ):
        require(isinstance(r.get(key), str) and r[key].strip(), f"Champ requis • {key}")
    img = r["imageUrl" if kind == "news" else "imagePath"]
    require(
        isinstance(img, str) or (kind == "instances" and img is None),
        "Adresse d’image invalide.",
    )
    if img:
        url(img)
        require(
            img.startswith((PAGES + "news/images/", PAGES + "instances/images/"))
            and ".." not in img,
            "Choisis une image locale ou une adresse du dossier images de Cookie Core.",
        )
    if kind == "news":
        url(r["url"])
        require(
            datetime.date.fromisoformat(r["publicationDate"]).isoformat()
            == r["publicationDate"],
            "Date invalide.",
        )
    else:
        asset = r.get("discordAssetKey", "")
        require(
            isinstance(asset, str)
            and (not asset or re.fullmatch(r"[A-Za-z0-9_-][A-Za-z0-9 _-]{0,63}", asset)),
            "Image Discord invalide. Utilise la clé affichée dans le Discord Developer Portal (lettres, chiffres, espaces, - et _).",
        )
        require(
            r["modLoader"] in [*LOADERS.values(), "VANILLA"],
            "Loader non pris en charge.",
        )
        if r["modLoader"] != "VANILLA":
            require(
                (r.get("loaderVersion") or "").strip(), "Version du loader requise."
            )
        if r["downloadUrl"] or r["sha256"]:
            url(r["downloadUrl"])
            require(
                re.fullmatch("[a-fA-F0-9]{64}", r["sha256"]),
                "Empreinte SHA-256 incorrecte.",
            )


def git(directory, *args):
    result = subprocess.run(
        ["git", "-c", "core.hooksPath=NUL", "-C", str(directory), *args],
        capture_output=True,
        env=ENV,
        timeout=90,
        creationflags=HIDDEN,
    )
    require(
        result.returncode == 0,
        "Opération Git refusée. Vérifie la connexion, les droits et les changements distants.",
    )
    return result.stdout.decode("utf-8").strip()


def snapshot(directory):
    result = {}
    for kind in KINDS:
        rows = read(directory / FILES[kind])
        for r in rows:
            validate(kind, r)
        require(
            len({r["id"] for r in rows}) == len(rows),
            "Identifiants distants en double.",
        )
        file = directory / COUNTERS[kind]
        last = read(file)["lastId"] if file.exists() else 0
        result[kind] = {"rows": rows, "last": max([last] + [r["id"] for r in rows])}
    return result


def checkout(folder):
    git(folder, "clone", "--quiet", "--depth=1", "--branch", "main", REMOTE, "public")
    return folder / "public"


def fetch():
    with tempfile.TemporaryDirectory(dir=HOME) as d:
        return snapshot(checkout(Path(d)))


def github(host, endpoint, method="GET", payload=None, auth=None):
    con = http.client.HTTPSConnection(host, timeout=180)
    headers = {
        "User-Agent": "CookieCore-Admin",
        "Accept": "application/vnd.github+json",
    }
    if auth:
        headers["Authorization"] = "Bearer " + auth
    if isinstance(payload, dict):
        headers["Content-Type"] = "application/json"
        payload = json.dumps(payload).encode()
    elif payload:
        headers.update(
            {
                "Content-Type": "application/zip",
                "Content-Length": str(os.fstat(payload.fileno()).st_size),
            }
        )
    try:
        con.request(method, endpoint, payload, headers)
        res = con.getresponse()
        data = res.read()
        if res.status == 404 and method == "GET":
            return None
        require(
            200 <= res.status < 300,
            f"GitHub a refusé la demande (HTTP {res.status}). Vérifie les droits ou le nom de version.",
        )
        return json.loads(data)
    finally:
        con.close()


def artifact(digest):
    tag = "pack-" + digest
    return tag, f"https://github.com/{REPO}/releases/download/{tag}/Prism-{digest}.zip"


def publish_zip(path, digest):
    require(sha(path) == digest, "Le fichier ZIP a changé.")
    tag, expected = artifact(digest)
    cred = subprocess.run(
        ["git", "credential", "fill"],
        input=b"protocol=https\nhost=github.com\nusername=ethemkalayci\n\n",
        capture_output=True,
        env=ENV,
        timeout=30,
        creationflags=HIDDEN,
    )
    password = next(
        (x[9:] for x in cred.stdout.decode().splitlines() if x.startswith("password=")),
        None,
    )
    require(password, "Session GitHub indisponible.")

    def api(route, method="GET", body=None):
        return github(
            "api.github.com", f"/repos/{REPO}/releases" + route, method, body, password
        )

    release = api("/tags/" + tag)
    if not release:
        release = next((r for r in api("?per_page=100") if r["tag_name"] == tag), None)
    if not release:
        release = api(
            "",
            "POST",
            dict(tag_name=tag, name="Export Prism • " + digest[:12], draft=True),
        )
    rid = release["id"]
    assets = release["assets"]
    if not assets and release["draft"]:
        with path.open("rb") as stream:
            assets = [
                github(
                    "uploads.github.com",
                    f"/repos/{REPO}/releases/{rid}/assets?name=Prism-{digest}.zip",
                    "POST",
                    stream,
                    password,
                )
            ]
    require(
        len(assets) == 1
        and assets[0]["digest"] == "sha256:" + digest
        and assets[0]["browser_download_url"] == expected,
        "Contenu de la version GitHub différent. Catalogue inchangé.",
    )
    if release["draft"]:
        api("/" + str(rid), "PATCH", {"draft": False, "make_latest": "false"})


def publish(kind, base, draft):
    # Existing incomplete records must remain readable and removable.
    if kind == "instances" and not draft["hide"] and draft["row"].get("visible", True):
        row = draft["row"]
        require(
            row.get("downloadUrl") and row.get("sha256"),
            "Publication impossible sans archive. Importe un ZIP Prism ou indique son lien HTTPS et son SHA-256.",
        )
        validate(kind, row)
    with tempfile.TemporaryDirectory(dir=HOME) as tmp:
        folder = checkout(Path(tmp))
        current = snapshot(folder)
        require(
            base == current[kind],
            "Le contenu distant a changé. Actualise puis vérifie ton brouillon.",
        )
        r = draft["row"]
        rows = current[kind]["rows"]
        previous = next((x for x in rows if x["id"] == r["id"]), None)
        require(
            previous == draft["original"],
            "La fiche a changé depuis sa création. Repars de la version publiée.",
        )
        files = [FILES[kind]]
        if draft["hide"]:
            require(previous is not None, "Cette fiche est déjà masquée.")
            rows[rows.index(previous)] = dict(previous, visible=False)
        else:
            validate(kind, r)
            if previous is not None:
                rows[rows.index(previous)] = r
            else:
                require(
                    draft.get("restore") or r["id"] > base["last"],
                    "Identifiant déjà attribué.",
                )
                rows.append(r)
            if kind == "instances" and draft.get("archive"):
                path = HOME / "assets" / draft["archive"]
                meta = pack_info(path)
                require(
                    all(r[k] == v for k, v in meta.items())
                    and r["downloadUrl"] == artifact(meta["sha256"])[1],
                    "Le ZIP ne correspond plus à la fiche.",
                )
                publish_zip(path, meta["sha256"])
            if draft.get("picture"):
                name = draft["picture"]
                source = HOME / "assets" / name
                require(sha(source) == name.split(".")[0], "L’image a changé.")
                relative = kind + "/images/" + name
                target = folder / relative
                target.parent.mkdir(exist_ok=True)
                target.write_bytes(source.read_bytes())
                files.append(relative)
        counter = COUNTERS[kind]
        last = max(base["last"], r["id"])
        if not (folder / counter).exists() or read(folder / counter)["lastId"] < last:
            write(folder / counter, {"lastId": last})
            files.append(counter)
        write(folder / FILES[kind], rows)
        updated = snapshot(folder)
        git(folder, "add", "--", *files)
        git(folder, "commit", "-m", f"Cookie Core • {kind} #{r['id']}")
        git(folder, "push", "origin", "HEAD:main")
        return updated[kind]
