import subprocess
import unittest
from datetime import date, timedelta
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

from daily_backup import NAME, expired, run


class RetentionTest(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.directory = Path(tmp.name)

    def test_calendar_tiers_survive_daily_rotation(self):
        first = date(2025, 12, 31)
        for offset in range(366):
            newest = self.directory / (first + timedelta(days=offset)).strftime(NAME)
            newest.touch()
            for path in expired(self.directory, newest):
                path.unlink()
        dates = {p.name[13:21] for p in self.directory.iterdir()}
        self.assertEqual(dates, {"20251231", "20261130", "20261224"} |
                         {f"202612{day}" for day in range(25, 32)})

    def test_retries_gaps_and_unrelated_files(self):
        old = self.directory / "baumkataster-20261231T010000Z.dump"
        newest = self.directory / "baumkataster-20261231T020000Z.dump"
        for name in (old.name, newest.name, "baumkataster-20261201T010000Z.dump",
                     "baumkataster-20261301T000000Z.dump", "manual.dump", ".tmp"):
            (self.directory / name).touch()
        (self.directory / "baumkataster-20251201T000000Z.dump").symlink_to(old)
        self.assertEqual(expired(self.directory, newest), {old})

    def test_unmounted_directory_blocks_dump(self):
        with patch("daily_backup.subprocess.check_output") as dump:
            with self.assertRaises(subprocess.CalledProcessError):
                run(self.directory)
            dump.assert_not_called()

    def test_failure_does_not_prune(self):
        with patch("daily_backup.subprocess.run"), patch("daily_backup.expired") as prune:
            with patch("daily_backup.subprocess.check_output", side_effect=OSError):
                with self.assertRaises(OSError):
                    run(self.directory)
            prune.assert_not_called()
