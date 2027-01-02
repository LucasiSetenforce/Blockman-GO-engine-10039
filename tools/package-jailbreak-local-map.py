#!/usr/bin/env python3
"""Bundle supplied client/server map folders as deterministic Android assets."""

import argparse
import os
import shutil
import zipfile
from pathlib import Path

GAME_IDS = ("g1014",)


def package_tree(source: Path, output: Path) -> None:
    files = sorted(path for path in source.rglob("*") if path.is_file() and path.name != "map-debug.zip")
    if not files:
        raise SystemExit("No runtime map files found in " + str(source))
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
        directories = set()
        for path in files:
            relative = path.relative_to(source)
            for parent in relative.parents:
                if str(parent) != ".":
                    directories.add(parent.as_posix() + "/")
        for relative in sorted(directories):
            info = zipfile.ZipInfo(relative, date_time=(2020, 1, 1, 0, 0, 0))
            info.create_system = 3
            info.compress_type = zipfile.ZIP_STORED
            info.external_attr = (0o40755 & 0xFFFF) << 16 | 0x10
            archive.writestr(info, b"")
        for path in files:
            relative = path.relative_to(source).as_posix()
            info = zipfile.ZipInfo(relative, date_time=(2020, 1, 1, 0, 0, 0))
            info.create_system = 3
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = (0o100644 & 0xFFFF) << 16
            with path.open("rb") as stream:
                archive.writestr(info, stream.read(), compress_type=zipfile.ZIP_DEFLATED, compresslevel=6)


def package_archive(source: Path, output: Path) -> None:
    """Repack a known-good map with explicit directories for Android's ZIP reader."""
    output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(source, "r") as original, zipfile.ZipFile(
        output, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6
    ) as archive:
        files = [info for info in original.infolist() if not info.is_dir()]
        directories = set()
        for info in files:
            parts = Path(info.filename).as_posix().split("/")[:-1]
            for index in range(1, len(parts) + 1):
                directories.add("/".join(parts[:index]) + "/")
        for relative in sorted(directories):
            info = zipfile.ZipInfo(relative, date_time=(2020, 1, 1, 0, 0, 0))
            info.create_system = 3
            info.compress_type = zipfile.ZIP_STORED
            info.external_attr = (0o40755 & 0xFFFF) << 16 | 0x10
            archive.writestr(info, b"")
        for source_info in files:
            info = zipfile.ZipInfo(source_info.filename, date_time=(2020, 1, 1, 0, 0, 0))
            info.create_system = 3
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = (0o100644 & 0xFFFF) << 16
            archive.writestr(info, original.read(source_info), compress_type=zipfile.ZIP_DEFLATED, compresslevel=6)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("source", type=Path, help="engine-map/engine-map source directory")
    parser.add_argument("--assets", type=Path, default=Path("engine-main/client/Shells/Android/Blockmango/app/src/main/assets/local-maps"))
    args = parser.parse_args()

    legacy_jailbreak = args.assets / "g1014.1706090787451.zip"
    for side in ("client", "server"):
        for game_id in GAME_IDS:
            root = args.source / side / "map" / "maps" / game_id
            matches = sorted(path for path in root.iterdir() if path.is_dir()) if root.is_dir() else []
            if len(matches) != 1:
                raise SystemExit("Expected one map folder for " + side + "/" + game_id + ", found " + str(len(matches)))
            output = args.assets / (game_id + "-" + side + ".zip")
            if side == "client" and game_id == "g1014" and legacy_jailbreak.is_file():
                # Keep the exact map payload that was already known to load in
                # the Android app, while adding directories the native extractor needs.
                package_archive(legacy_jailbreak, output)
            else:
                source_map = matches[0]
                # Client trees include a second editor snapshot under
                # map-debug/. That is the actual map payload; adding both it
                # and the outer folder duplicates files and breaks the
                # runtime checksums.md5 file-count validation.
                debug_map = source_map / "map-debug"
                if side == "client" and debug_map.is_dir():
                    source_map = debug_map
                package_tree(source_map, output)
            print(game_id, side, output.stat().st_size)


if __name__ == "__main__":
    main()
