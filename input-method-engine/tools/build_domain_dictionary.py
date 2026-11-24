# /// script
# requires-python = ">=3.10"
# dependencies = ["pypinyin==0.55.0"]
# ///
"""Compile maintainer word lists into offline Android assets."""

import argparse
import hashlib
import re
import sqlite3
from collections import defaultdict
from contextlib import closing
from functools import lru_cache
from pathlib import Path
from tempfile import TemporaryDirectory

from pypinyin import Style, lazy_pinyin, pinyin
from pypinyin.phrases_dict import phrases_dict


@lru_cache(maxsize=8192)
def readings(character):
    return pinyin(character, style=Style.NORMAL, heteronym=True)[0]


def pronunciation(word):
    proposed = " ".join(lazy_pinyin(word, style=Style.NORMAL))
    if any(not "\u3400" <= c <= "\u9fff" for c in word):
        return proposed, "含非基础汉字，请指定输入拼音"
    if word in phrases_dict:
        alternatives = pinyin([word], style=Style.NORMAL, heteronym=True)
    else:
        alternatives = [readings(c) for c in word]
    if any(len(syllables) > 1 for syllables in alternatives):
        return proposed, "存在多种无声调拼写，请确认读音"
    return proposed, ""


def collect(source):
    # Collect all explicit readings before resolving any automatic entry.
    explicit = defaultdict(set)
    locations = {}
    for path in sorted(source.rglob("*")):
        if not path.is_file() or path.suffix.lower() not in {".txt", ".tsv"}:
            continue
        for number, line in enumerate(path.read_text(encoding="utf-8-sig").splitlines(), 1):
            if not line.strip() or line.lstrip().startswith("#"):
                continue
            fields = [field.strip() for field in line.split("\t")]
            word = fields[0]
            location = f"{path.relative_to(source).as_posix()}:{number}"
            if len(fields) > 2 or not word:
                raise ValueError(f"{location}: expected a word and optional tab-separated pinyin")
            locations.setdefault(word, location)
            if len(fields) == 2:
                code = " ".join(fields[1].lower().replace("ü", "v").split())
                if not re.fullmatch(r"[a-z]+(?: [a-z]+)*", code):
                    raise ValueError(f"{location}: expected untoned pinyin separated by spaces")
                explicit[word].add(code)

    rows = []
    review = []
    for word, location in locations.items():
        codes = explicit.get(word)
        if not codes:
            code, reason = pronunciation(word)
            if reason or not re.fullmatch(r"[a-z]+(?: [a-z]+)*", code):
                review.append((location, word, code, reason or "需要手工拼音"))
                continue
            codes = {code}
        for code in sorted(codes):
            key = code.replace(" ", "")
            if len(key) > 128:
                review.append((location, word, code, "超过引擎的 128 字符输入上限"))
                continue
            rows.append((key, code, word))
    return sorted(rows), review


def build(source, assets, report):
    rows, review = collect(source)
    target = assets / "ime"
    target.mkdir(parents=True, exist_ok=True)
    report.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=target.parent) as temp:
        db = Path(temp) / "domain_pinyin.db"
        with closing(sqlite3.connect(db)) as connection, connection:
            connection.execute("""CREATE TABLE words (
                inputcode TEXT NOT NULL, displaycode TEXT NOT NULL, display TEXT NOT NULL,
                PRIMARY KEY(inputcode,displaycode,display)) WITHOUT ROWID""")
            connection.executemany("INSERT INTO words VALUES (?,?,?)", rows)
        digest = Path(temp) / "domain_pinyin.sha256"
        digest.write_text(hashlib.sha256(db.read_bytes()).hexdigest() + "\n", encoding="ascii")
        db.replace(target / db.name)
        digest.replace(target / digest.name)
    with report.open("w", encoding="utf-8", newline="\n") as stream:
        stream.write("来源\t词条\t建议拼音\t原因\n")
        for row in review:
            stream.write("\t".join(row) + "\n")
    print(f"Domain dictionary: {len(rows)} entries, {len(review)} for review ({report})")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for arg in ("source", "assets", "report"):
        parser.add_argument(arg, type=Path)
    args = parser.parse_args()
    build(args.source, args.assets, args.report)
