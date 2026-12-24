#!/usr/bin/env python3
"""Prépare un ZIP Prism MontDino sans modifier l'export source.

Usage (PowerShell): py -3 tools/preparer_montdino.py "C:\\chemin\\MontDino-1.0.0(2).zip"
Le résultat reste LOCAL, ne pas publier avant revue des licences des mods.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

REMOVE = {"minecraft/config/resourceful-config-web.json"}


def main():
    parser = argparse.ArgumentParser(description="Nettoie un export Prism MontDino, sans altérer l'original.")
    parser.add_argument("source", type=Path, help="Export Prism original (.zip)")
    parser.add_argument("--output", type=Path, default=Path("MontDino-Prism-1.0.1-nettoye.zip"))
    args = parser.parse_args()
    source, output = args.source.resolve(), args.output.resolve()
    if source == output:
        parser.error("L'archive de sortie doit être différente de l'original !")
    if output.exists():
        parser.error("La sortie existe déjà ; refuse de l'écraser : " + str(output))
    if not source.is_file():
        parser.error("Archive source introuvable.")

    with ZipFile(source) as zin:
        names = set(zin.namelist())
        essential = {"instance.cfg", "mmc-pack.json", "flame/manifest.json", "flame/overrides.txt"}
        if not essential.issubset(names):
            parser.error("Ce n'est pas l'export Prism MontDino attendu.")
        mods = [n for n in names if n.startswith("minecraft/mods/") and n.lower().endswith(".jar")]
        if len(mods) != 65:
            parser.error(f"65 mods JAR attendus, {len(mods)} détectés. Inspecter l'export.")
        with ZipFile(output, "w", compression=ZIP_DEFLATED, compresslevel=6, allowZip64=True) as zout:
            for info in zin.infolist():
                if info.filename in REMOVE:
                    continue
                data = zin.read(info.filename)
                if info.filename == "flame/overrides.txt":
                    text = data.decode("utf-8")
                    data = "".join(line for line in text.splitlines(keepends=True)
                                   if line.strip() != "config/resourceful-config-web.json").encode("utf-8")
                elif info.filename == "flame/manifest.json":
                    manifest = json.loads(data)
                    manifest["name"] = "MontDino"
                    manifest["version"] = "1.0.1"
                    data = (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
                elif info.filename == "instance.cfg":
                    text = data.decode("utf-8-sig")
                    text = re.sub(r"(?m)^uuid=[^\r\n]*(?:\r?\n)?", "", text)
                    text = re.sub(r"(?m)^name=[^\r\n]*", "name=MontDino", text)
                    text = re.sub(r"(?m)^ManagedPackName=[^\r\n]*", "ManagedPackName=MontDino-1.0.1", text)
                    data = text.encode("utf-8")
                new = ZipInfo(info.filename, date_time=info.date_time)
                new.compress_type = ZIP_DEFLATED
                new.external_attr = info.external_attr
                new.comment = info.comment
                zout.writestr(new, data, compress_type=ZIP_DEFLATED, compresslevel=6)
    with ZipFile(output) as z:
        bad = z.testzip()
        if bad:
            raise RuntimeError("Erreur d'intégrité du ZIP : " + bad)
        assert "minecraft/config/resourceful-config-web.json" not in z.namelist()
        assert "uuid=" not in z.read("instance.cfg").decode("utf-8")
    digest = hashlib.sha256()
    with output.open("rb") as file:
        for block in iter(lambda: file.read(1024 * 1024), b""):
            digest.update(block)
    sha256 = digest.hexdigest()
    print("ZIP nettoyé :", output)
    print("SHA-256     :", sha256)
    print("Mods JAR    :", len(mods))
    print("Conserve cet SHA-256 pour le catalogue, après publication de cet exact ZIP.")
    print("Ne publie PAS les JAR sans vérifier les autorisations de redistribution.")


if __name__ == "__main__":
    main()
