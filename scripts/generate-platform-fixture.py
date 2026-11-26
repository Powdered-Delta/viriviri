#!/usr/bin/env python3
"""Generate the entirely original, offline Fake platform video fixtures.

Requires only Python's standard library and an explicitly supplied ffmpeg executable with
libx264. No download, package installation, PATH mutation, external image, audio, or movie
is performed by this script. The generated geometric artwork and video fixtures are CC0-1.0.
The encoder's own license is separate; do not package its executable into the Android app.

Example (from the repository root):
    python scripts/generate-platform-fixture.py --ffmpeg <ffmpeg-executable>

Two silent 12-second 320x180/12fps AVC Constrained Baseline, yuv420p MP4 videos are generated.
Each has a 1-second keyframe interval and fast-start indexing. Twelve seconds intentionally
crosses the Fake provider's 10-second danmaku window, allowing a real seek across that boundary.
A full ffmpeg software decode is checked; this is NOT Media3 or Quest hardware decode evidence.
"""

from __future__ import annotations

import argparse
import hashlib
from pathlib import Path
import subprocess


DURATION_SECONDS = 12
ROOT = Path(__file__).resolve().parents[1]
DEFAULT_OUTPUT = ROOT / "app/src/debug/assets/platforms"
PALETTES = {
    "warm": ("ff7043", "ffca28", "ef5350"),
    "cool": ("42a5f5", "26c6da", "7e57c2"),
}


def filters(colors: tuple[str, str, str]) -> str:
    parts = [f"color=c=0x182030:size=320x180:rate=12:duration={DURATION_SECONDS}"]
    for index, color in enumerate(colors):
        parts.append(f"drawbox=x={20 + index * 100}:y=20:w=80:h=140:color=0x{color}:t=fill")
    parts += ["fade=t=in:st=0:d=2", "fade=t=out:st=10:d=2"]
    return ",".join(parts)


def verify(ffmpeg: Path, target: Path) -> None:
    data = target.read_bytes()
    if data[4:8] != b"ftyp" or b"avc1" not in data or b"avcC" not in data or b"mdat" not in data:
        raise RuntimeError(f"Not an AVC MP4: {target}")
    if len(data) > 100 * 1024:
        raise RuntimeError(f"Fixture exceeds the 100 KiB budget: {target}")
    # Inherited stdout/stderr, no shell or hidden piped subprocess. Decode every video frame.
    subprocess.run(
        [str(ffmpeg), "-hide_banner", "-nostdin", "-v", "error", "-xerror",
         "-i", str(target), "-map", "0:v:0", "-f", "null", "-"],
        check=True,
    )
    print(f"{target.name}: {len(data)} bytes; sha256={hashlib.sha256(data).hexdigest()}; "
          "AVC container + ffmpeg software decode verified (not device validation)")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--ffmpeg", required=True, type=Path, help="Existing encoder executable; never downloaded here")
    parser.add_argument("--output-dir", type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--overwrite", action="store_true", help="Explicitly replace existing generated warm/cool MP4 files")
    parser.add_argument("--verify-only", action="store_true", help="Check existing files without regenerating them")
    args = parser.parse_args()
    ffmpeg = args.ffmpeg.resolve(strict=True)
    if not ffmpeg.is_file():
        parser.error("--ffmpeg must be an executable file")
    output = args.output_dir.resolve()
    targets = {name: output / f"{name}.mp4" for name in PALETTES}
    if not args.verify_only and not args.overwrite:
        existing = [str(path) for path in targets.values() if path.exists()]
        if existing:
            parser.error("Refusing to replace existing fixtures without --overwrite: " + ", ".join(existing))
    if not args.verify_only:
        output.mkdir(parents=True, exist_ok=True)
    for name, target in targets.items():
        if not args.verify_only:
            subprocess.run(
                [str(ffmpeg), "-hide_banner", "-nostdin", "-v", "error", "-xerror",
                 "-f", "lavfi", "-i", filters(PALETTES[name]), "-an",
                 "-c:v", "libx264", "-profile:v", "baseline", "-level:v", "3.0",
                 "-pix_fmt", "yuv420p", "-preset", "slow", "-crf", "28",
                 "-g", "12", "-keyint_min", "12", "-sc_threshold", "0", "-threads", "1",
                 "-fflags", "+bitexact", "-flags:v", "+bitexact", "-map_metadata", "-1",
                 "-movflags", "+faststart", "-y" if args.overwrite else "-n", str(target)],
                check=True,
            )
        verify(ffmpeg, target)


if __name__ == "__main__":
    main()
