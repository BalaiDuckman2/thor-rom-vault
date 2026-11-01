#!/usr/bin/env python3
"""
roms_server.py — génère roms.json à partir de vos dumps et les sert en HTTP sur le réseau local.

Arborescence attendue (le 1er sous-dossier donne la plateforme) :

    D:/Dumps/
      ps2/   _summer Double Sharp (Japan).iso
      gba/   Mon Jeu (France).zip
      psx/   Autre Jeu (Europe).chd
      ...

Usage rapide :
    python roms_server.py D:/Dumps
    -> manifeste : http://<ip-du-pc>:8080/roms.json  (à ajouter dans l'onglet Sources de l'app)

Aucune dépendance externe (Python 3.9+).
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import socket
import sys
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import quote, unquote, urlsplit, parse_qs
import unicodedata
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

CACHE_NAME = ".roms_cache.json"

# Fichiers ignorés (métadonnées, sauvegardes, images de jaquette…)
IGNORED_EXT = {
    ".txt", ".nfo", ".json", ".xml", ".db", ".ini", ".cfg", ".log", ".sfv", ".md5", ".sha1",
    ".png", ".jpg", ".jpeg", ".webp", ".gif", ".srm", ".sav", ".state", ".ds_store",
}
COVER_EXT = (".png", ".jpg", ".jpeg", ".webp")
COVER_DIRS = ("covers", "media/covers", "boxart", "media/boxart", "images")

# Alias -> dossier ES-DE / Daijishō (même logique que l'application Android)
ALIASES = {
    "famicom": "nes", "fc": "nes",
    "sfc": "snes", "superfamicom": "snes", "supernintendo": "snes",
    "nintendo64": "n64",
    "gamecube": "gc", "ngc": "gc",
    "gameboy": "gb", "gameboycolor": "gbc", "gameboyadvance": "gba",
    "ds": "nds", "nintendods": "nds", "3ds": "n3ds",
    "ps1": "psx", "playstation": "psx", "psone": "psx",
    "playstation2": "ps2", "playstation3": "ps3", "playstationportable": "psp", "vita": "psvita",
    "genesis": "megadrive", "md": "megadrive", "segagenesis": "megadrive",
    "sms": "mastersystem", "megacd": "segacd", "32x": "sega32x", "dc": "dreamcast", "gg": "gamegear",
    "tg16": "pcengine", "turbografx16": "pcengine", "pce": "pcengine",
    "ws": "wonderswan", "wsc": "wonderswancolor",
}


def normalize_platform(name: str) -> str:
    key = re.sub(r"[^a-z0-9]", "", name.lower())
    return ALIASES.get(key, key) or "unknown"


def human_size(n: int) -> str:
    units = ["B", "KB", "MB", "GB", "TB"]
    v = float(n)
    i = 0
    while v >= 1024 and i < len(units) - 1:
        v /= 1024
        i += 1
    return f"{n} B" if i == 0 else f"{v:.2f} {units[i]}"


def iso_utc(ts: float) -> str:
    return datetime.fromtimestamp(ts, tz=timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.") + \
        f"{int((ts % 1) * 1000):03d}Z"


def sha1_of(path: Path) -> str:
    h = hashlib.sha1()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(4 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def lan_ip() -> str:
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("10.255.255.255", 1))  # aucun paquet envoyé : sert juste à choisir l'interface
        return s.getsockname()[0]
    except OSError:
        return "127.0.0.1"
    finally:
        s.close()


def url_path(rel: Path) -> str:
    return "/files/" + "/".join(quote(p) for p in rel.parts)


# ---------------------------------------------------------------- Notes (LaunchBox Games Database)

LAUNCHBOX_URL = "https://gamesdb.launchbox-app.com/Metadata.zip"

# Dossier ES-DE -> plateforme LaunchBox
LB_PLATFORMS = {
    "nes": "Nintendo Entertainment System", "snes": "Super Nintendo Entertainment System",
    "n64": "Nintendo 64", "gc": "Nintendo GameCube", "wii": "Nintendo Wii", "wiiu": "Nintendo Wii U",
    "switch": "Nintendo Switch", "gb": "Nintendo Game Boy", "gbc": "Nintendo Game Boy Color",
    "gba": "Nintendo Game Boy Advance", "nds": "Nintendo DS", "n3ds": "Nintendo 3DS",
    "virtualboy": "Nintendo Virtual Boy", "psx": "Sony Playstation", "ps2": "Sony Playstation 2",
    "ps3": "Sony Playstation 3", "psp": "Sony PSP", "psvita": "Sony Playstation Vita",
    "mastersystem": "Sega Master System", "megadrive": "Sega Genesis", "segacd": "Sega CD",
    "sega32x": "Sega 32X", "saturn": "Sega Saturn", "dreamcast": "Sega Dreamcast", "gamegear": "Sega Game Gear",
    "pcengine": "NEC TurboGrafx-16", "pcenginecd": "NEC TurboGrafx-CD", "neogeo": "SNK Neo Geo AES",
    "ngpc": "SNK Neo Geo Pocket Color", "arcade": "Arcade", "mame": "Arcade", "fbneo": "Arcade",
    "atari2600": "Atari 2600", "atari7800": "Atari 7800", "lynx": "Atari Lynx",
    "wonderswan": "WonderSwan", "wonderswancolor": "WonderSwan Color", "dos": "MS-DOS", "pico8": "PICO-8",
}

_ARTICLE_SUFFIX = re.compile(r"^(.*?), (The|A|An|Le|La|Les|L'|Der|Die|Das|El|Il)\b(.*)$", re.IGNORECASE)
_TAGS = re.compile(r"\s*[\(\[][^\)\]]*[\)\]]")


def title_key(name: str) -> str:
    """Clé de comparaison : « Legend of Zelda, The - A Link (Europe) » -> « legendofzeldaalink »."""
    n = _TAGS.sub("", name).strip()
    m = _ARTICLE_SUFFIX.match(n)
    if m:
        n = f"{m.group(2)} {m.group(1)}{m.group(3)}"
    n = unicodedata.normalize("NFKD", n).encode("ascii", "ignore").decode().lower().replace("&", "and")
    n = re.sub(r"^(the|a|an)\s+", "", n)
    return re.sub(r"[^a-z0-9]", "", n)


class Ratings:
    """
    Notes de la communauté LaunchBox (0-5) et nombre de votes, indexées par plateforme et titre.
    L'archive (~110 Mo) n'est téléchargée qu'une fois ; on garde un petit index JSON (rafraîchi tous les 30 jours).
    """

    def __init__(self, cache_dir: Path, max_age_days: int = 30):
        self.cache_dir = cache_dir
        self.index_path = cache_dir / "launchbox_index.json"
        self.max_age = max_age_days * 86400
        self.index: dict[str, dict[str, list]] = {}

    def load(self) -> None:
        fresh = self.index_path.is_file() and time.time() - self.index_path.stat().st_mtime < self.max_age
        if not fresh:
            try:
                self._build()
            except Exception as e:  # réseau coupé, archive corrompue… : on garde l'ancien index s'il existe
                print(f"  ! notes LaunchBox indisponibles ({e})", file=sys.stderr)
        if self.index_path.is_file():
            self.index = json.loads(self.index_path.read_text(encoding="utf-8"))

    def _build(self) -> None:
        self.cache_dir.mkdir(parents=True, exist_ok=True)
        zip_path = self.cache_dir / "Metadata.zip"
        print("Téléchargement de la base de notes LaunchBox (~110 Mo, une fois par mois)…")
        req = urllib.request.Request(LAUNCHBOX_URL, headers={"User-Agent": "Mozilla/5.0 (RomVaultServer)"})
        with urllib.request.urlopen(req, timeout=60) as resp, zip_path.open("wb") as out:
            total = int(resp.headers.get("Content-Length") or 0)
            done = 0
            while chunk := resp.read(1 << 20):
                out.write(chunk)
                done += len(chunk)
                if total:
                    print(f"\r  {done * 100 // total}%", end="", flush=True)
        print("\nIndexation des notes…")
        wanted = set(LB_PLATFORMS.values())
        by_id: dict[str, tuple[str, list]] = {}
        index: dict[str, dict[str, list]] = {p: {} for p in wanted}

        def put(platform: str, name: str, data: list) -> None:
            key = title_key(name)
            if not key:
                return
            cur = index[platform].get(key)
            if cur is None or data[1] > cur[1]:  # homonymes : on garde le plus voté
                index[platform][key] = data

        with zipfile.ZipFile(zip_path) as z, z.open("Metadata.xml") as f:
            alternates = []
            for _, el in ET.iterparse(f):
                if el.tag == "Game":
                    platform = el.findtext("Platform") or ""
                    if platform in wanted:
                        rating = float(el.findtext("CommunityRating") or 0)
                        votes = int(el.findtext("CommunityRatingCount") or 0)
                        genre = (el.findtext("Genres") or "").split(";")[0].strip()
                        year = (el.findtext("ReleaseDate") or "")[:4]
                        data = [round(rating, 2), votes, genre, int(year) if year.isdigit() else 0]
                        by_id[el.findtext("DatabaseID") or ""] = (platform, data)
                        put(platform, el.findtext("Name") or "", data)
                    el.clear()
                elif el.tag == "GameAlternateName":
                    alternates.append((el.findtext("DatabaseID") or "", el.findtext("AlternateName") or ""))
                    el.clear()
        for db_id, alt in alternates:  # noms régionaux / alternatifs
            if db_id in by_id:
                platform, data = by_id[db_id]
                put(platform, alt, data)
        self.index_path.write_text(json.dumps(index, separators=(",", ":")), encoding="utf-8")
        zip_path.unlink(missing_ok=True)
        print(f"Index des notes prêt ({sum(len(v) for v in index.values())} titres).")

    def lookup(self, platform: str, title: str) -> list | None:
        lb = LB_PLATFORMS.get(platform)
        return self.index.get(lb, {}).get(title_key(title)) if lb else None


class Library:
    """Scanne le dossier de dumps et construit le manifeste (avec cache des SHA-1)."""

    def __init__(self, root: Path, name: str, base_url: str, with_sha1: bool, workers: int, ratings: Ratings | None = None):
        self.root = root
        self.name = name
        self.base_url = base_url.rstrip("/")
        self.with_sha1 = with_sha1
        self.workers = workers
        self.ratings = ratings
        self.cache_path = root / CACHE_NAME
        self.lock = threading.Lock()
        self.manifest: dict = {"name": name, "downloads": []}

    def _load_cache(self) -> dict:
        try:
            return json.loads(self.cache_path.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            return {}

    def _save_cache(self, cache: dict) -> None:
        try:
            self.cache_path.write_text(json.dumps(cache, indent=0), encoding="utf-8")
        except OSError as e:
            print(f"  ! cache non enregistré : {e}", file=sys.stderr)

    def _find_cover(self, platform_dir: Path, file: Path) -> Path | None:
        stem = file.stem
        candidates = [file.with_suffix(ext) for ext in COVER_EXT]
        for d in COVER_DIRS:
            candidates += [platform_dir / d / (stem + ext) for ext in COVER_EXT]
        return next((c for c in candidates if c.is_file()), None)

    def scan(self) -> dict:
        started = time.time()
        cache = self._load_cache()
        entries = []  # (platform, platform_dir, file, stat)
        for platform_dir in sorted(p for p in self.root.iterdir() if p.is_dir() and not p.name.startswith(".")):
            platform = normalize_platform(platform_dir.name)
            for dirpath, dirnames, filenames in os.walk(platform_dir):
                # on ne descend pas dans les dossiers de jaquettes / médias
                dirnames[:] = [d for d in dirnames if not d.startswith(".") and d.lower() not in {"covers", "media", "boxart", "images"}]
                for fn in filenames:
                    f = Path(dirpath) / fn
                    if fn.startswith(".") or f.suffix.lower() in IGNORED_EXT:
                        continue
                    entries.append((platform, platform_dir, f, f.stat()))

        to_hash = []
        if self.with_sha1:
            for _, _, f, st in entries:
                key = str(f.relative_to(self.root))
                c = cache.get(key)
                if not c or c.get("size") != st.st_size or c.get("mtime") != int(st.st_mtime):
                    to_hash.append((key, f, st))

        if to_hash:
            total = sum(st.st_size for _, _, st in to_hash)
            print(f"Calcul SHA-1 de {len(to_hash)} fichier(s) ({human_size(total)})… (mis en cache pour la suite)")
            done = 0

            def work(item):
                key, f, st = item
                return key, sha1_of(f), st

            with ThreadPoolExecutor(max_workers=self.workers) as pool:
                for key, digest, st in pool.map(work, to_hash):
                    cache[key] = {"size": st.st_size, "mtime": int(st.st_mtime), "sha1": digest}
                    done += 1
                    print(f"  [{done}/{len(to_hash)}] {key}")
            self._save_cache(cache)

        downloads = []
        rated = 0
        for platform, platform_dir, f, st in entries:
            rel = f.relative_to(self.root)
            item = {
                "title": f.stem,
                "uris": [self.base_url + url_path(rel)],
                "uploadDate": iso_utc(st.st_mtime),
                "fileSize": human_size(st.st_size),
                "platform": platform,
                "fileSizeBytes": st.st_size,
            }
            if self.with_sha1:
                item["sha1"] = cache[str(rel)]["sha1"]
            cover = self._find_cover(platform_dir, f)
            if cover:
                item["cover"] = self.base_url + url_path(cover.relative_to(self.root))
            info = self.ratings.lookup(platform, f.stem) if self.ratings else None
            if info:
                rating, votes, genre, year = info
                if votes > 0:
                    item["rating"] = rating
                    item["ratingCount"] = votes
                if genre:
                    item["genre"] = genre
                if year:
                    item["year"] = year
                rated += 1
            downloads.append(item)

        downloads.sort(key=lambda d: (d["platform"], d["title"].lower()))
        manifest = {"name": self.name, "downloads": downloads}
        with self.lock:
            self.manifest = manifest
        print(f"{len(downloads)} ROM(s) indexée(s) en {time.time() - started:.1f}s"
              + (f", {rated} avec note LaunchBox" if self.ratings else ""))
        return manifest


def make_handler(lib: Library):
    root = lib.root.resolve()

    class Handler(BaseHTTPRequestHandler):
        server_version = "RomVaultServer/1.0"
        protocol_version = "HTTP/1.1"

        def log_message(self, fmt, *args):
            sys.stderr.write(f"{self.address_string()} - {fmt % args}\n")

        def _send_json(self, data: dict):
            body = json.dumps(data, ensure_ascii=False, indent=2).encode("utf-8")
            self.send_response(HTTPStatus.OK)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-cache")
            self.end_headers()
            if self.command != "HEAD":
                self.wfile.write(body)

        def do_HEAD(self):
            self.do_GET()

        def do_GET(self):
            parts = urlsplit(self.path)
            path = unquote(parts.path)
            if path in ("/", "/roms.json"):
                if "refresh" in parse_qs(parts.query):
                    lib.scan()
                with lib.lock:
                    return self._send_json(lib.manifest)
            if not path.startswith("/files/"):
                return self.send_error(HTTPStatus.NOT_FOUND)

            target = (root / path[len("/files/"):]).resolve()
            # Protection contre la traversée de répertoires
            if root not in target.parents or not target.is_file() or target.name == CACHE_NAME:
                return self.send_error(HTTPStatus.NOT_FOUND)
            self._send_file(target)

        def _send_file(self, target: Path):
            size = target.stat().st_size
            start, end = 0, size - 1
            status = HTTPStatus.OK
            rng = self.headers.get("Range")
            if rng:
                m = re.fullmatch(r"bytes=(\d*)-(\d*)", rng.strip())
                if not m or (not m.group(1) and not m.group(2)):
                    return self._range_not_satisfiable(size)
                if m.group(1):
                    start = int(m.group(1))
                    end = int(m.group(2)) if m.group(2) else size - 1
                else:  # suffixe : les N derniers octets
                    start = max(0, size - int(m.group(2)))
                end = min(end, size - 1)
                if start > end or start >= size:
                    return self._range_not_satisfiable(size)
                status = HTTPStatus.PARTIAL_CONTENT

            length = end - start + 1
            self.send_response(status)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Accept-Ranges", "bytes")
            self.send_header("Content-Length", str(length))
            self.send_header("Last-Modified", self.date_time_string(target.stat().st_mtime))
            if status == HTTPStatus.PARTIAL_CONTENT:
                self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
            self.end_headers()
            if self.command == "HEAD":
                return
            try:
                with target.open("rb") as f:
                    f.seek(start)
                    remaining = length
                    while remaining > 0:
                        chunk = f.read(min(1 << 20, remaining))
                        if not chunk:
                            break
                        self.wfile.write(chunk)
                        remaining -= len(chunk)
            except (BrokenPipeError, ConnectionResetError):
                pass  # client parti (pause / coupure) : il reprendra avec un Range

        def _range_not_satisfiable(self, size: int):
            self.send_response(HTTPStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
            self.send_header("Content-Range", f"bytes */{size}")
            self.send_header("Content-Length", "0")
            self.end_headers()

    return Handler


def main() -> None:
    ap = argparse.ArgumentParser(description="Génère roms.json et sert vos dumps en HTTP sur le réseau local.")
    ap.add_argument("root", type=Path, help="dossier racine des dumps (sous-dossiers = plateformes)")
    ap.add_argument("--port", type=int, default=8080, help="port HTTP (défaut 8080)")
    ap.add_argument("--bind", default="0.0.0.0", help="adresse d'écoute (défaut 0.0.0.0)")
    ap.add_argument("--name", default="nas", help="nom de la source affiché dans l'app (défaut : nas)")
    ap.add_argument("--base-url", help="URL publique à écrire dans le manifeste (défaut http://<ip-lan>:<port>)")
    ap.add_argument("--no-sha1", action="store_true", help="ne pas calculer les SHA-1 (plus rapide, pas de vérification)")
    ap.add_argument("--workers", type=int, default=2, help="threads de hachage (défaut 2, augmentez sur SSD)")
    ap.add_argument("--output", type=Path, help="écrit aussi le manifeste dans ce fichier (ex. roms.json)")
    ap.add_argument("--no-serve", action="store_true", help="génère le manifeste puis quitte")
    ap.add_argument("--no-ratings", action="store_true", help="ne pas ajouter les notes LaunchBox")
    ap.add_argument("--cache-dir", type=Path, default=Path.home() / ".cache" / "romvault",
                    help="dossier de cache de la base de notes (défaut ~/.cache/romvault)")
    args = ap.parse_args()
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")

    root = args.root.expanduser().resolve()
    if not root.is_dir():
        sys.exit(f"Dossier introuvable : {root}")
    base_url = args.base_url or f"http://{lan_ip()}:{args.port}"

    ratings = None
    if not args.no_ratings:
        ratings = Ratings(args.cache_dir)
        ratings.load()
    lib = Library(root, args.name, base_url, with_sha1=not args.no_sha1, workers=max(1, args.workers), ratings=ratings)
    manifest = lib.scan()
    if args.output:
        args.output.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"Manifeste écrit dans {args.output}")
    if args.no_serve:
        return

    server = ThreadingHTTPServer((args.bind, args.port), make_handler(lib))
    print()
    print(f"Serveur prêt. Ajoutez cette source dans l'app :  {base_url}/roms.json")
    print(f"(Rescanner sans redémarrer : {base_url}/roms.json?refresh=1 — Ctrl+C pour arrêter)")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nArrêt.")
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
