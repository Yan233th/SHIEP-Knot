# /// script
# requires-python = ">=3.10"
# dependencies = ["xlrd==2.0.2"]
# ///
"""Update the public academic calendar and classroom timetable archives."""

import argparse
import subprocess
import sys
from xml.etree.ElementTree import ParseError
from zipfile import BadZipFile

import calendars


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset", nargs="?", choices=("all", "calendar", "rooms"), default="all")
    parser.add_argument("--refresh", action="store_true", help="reread attachments even when their URLs match")
    args = parser.parse_args()
    if args.dataset in ("all", "calendar"):
        calendars.sync(args.refresh)
    if args.dataset in ("all", "rooms"):
        import rooms

        rooms.sync(args.refresh)


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, KeyError, ImportError, ParseError, BadZipFile, subprocess.CalledProcessError) as exc:
        sys.exit(f"Sync failed: {exc}")
