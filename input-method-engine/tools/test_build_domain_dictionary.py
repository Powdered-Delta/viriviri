import hashlib
import shutil
import sqlite3
import unittest
from contextlib import closing
from pathlib import Path
from tempfile import TemporaryDirectory

from build_domain_dictionary import build, collect


class DomainDictionaryTest(unittest.TestCase):
    def test_package_merge_review_and_rebuild(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "source"
            source.mkdir()
            (source / "first.txt").write_text("枪火摇\n重庆落地签\n弹幕\nUP主\n重阳\n", encoding="utf-8-sig")
            second = source / "second.tsv"
            second.write_text("弹幕\tdan mu\n重阳\tchong yang\n重阳\tzhong yang\n弹幕\tdan mu\n", encoding="utf-8")
            assets, report = root / "assets", root / "report.tsv"
            db = assets / "ime/domain_pinyin.db"
            digest = db.with_suffix(".sha256")
            build(source, assets, report)
            with closing(sqlite3.connect(db)) as connection:
                rows = connection.execute("SELECT inputcode,displaycode,display FROM words ORDER BY inputcode").fetchall()
            self.assertEqual(rows, [
                ("chongyang", "chong yang", "重阳"), ("danmu", "dan mu", "弹幕"),
                ("qianghuoyao", "qiang huo yao", "枪火摇"), ("zhongyang", "zhong yang", "重阳")])
            self.assertIn("first.txt:2\t重庆落地签", report.read_text(encoding="utf-8"))
            self.assertIn("first.txt:4\tUP主", report.read_text(encoding="utf-8"))
            original = db.read_bytes()
            self.assertEqual(digest.read_text().strip(), hashlib.sha256(original).hexdigest())
            build(source, assets, report)
            self.assertEqual(original, db.read_bytes())
            second.unlink()
            build(source, assets, report)
            with closing(sqlite3.connect(db)) as connection:
                self.assertEqual(connection.execute("SELECT count(*) FROM words WHERE inputcode='zhongyang'").fetchone(), (0,))

    def test_malformed_explicit_code_reports_the_source_line(self):
        with TemporaryDirectory() as directory:
            source = Path(directory)
            (source / "bad.txt").write_text("# comment\n弹幕\tdan4 mu4\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "bad.txt:2"):
                collect(source)

    def test_curated_sample_has_no_unresolved_pronunciations(self):
        packaged = Path(__file__).resolve().parents[1] / "lexicons"
        with TemporaryDirectory() as directory:
            source = Path(directory)
            for filename in ("bilibili-memes.sample.tsv", "video.txt"):
                shutil.copyfile(packaged / filename, source / filename)
            rows, review = collect(source)
        self.assertEqual(review, [])
        self.assertIn(("waixingxiaolvmao", "wai xing xiao lv mao", "外星小绿猫"), rows)
        self.assertIn(("danmu", "dan mu", "弹幕"), rows)


if __name__ == "__main__":
    unittest.main()
