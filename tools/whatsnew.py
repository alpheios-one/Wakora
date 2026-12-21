#!/usr/bin/env python3
"""Writes the Google Play release notes from the app's version history.

The history in distribution/changelog/changelog-<locale>.md is the one source: the app shows it under
Settings > What's new, and the notes for Google Play (distribution/whatsnew/whatsnew-<locale>) are the
newest entry of it. Run this after adding an entry:

    python3 tools/whatsnew.py          writes the release notes
    python3 tools/whatsnew.py --check  checks them (used by CI), changes nothing

An entry is "## <version> | <date>" followed by one "- " line per change, newest entry first.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LOCALES = {
    "en-US": "New in version {v}:",
    "de-DE": "Neu in Version {v}:",
    "fr-FR": "Nouveau dans la version {v} :",
    "it-IT": "Novità nella versione {v}:",
    "es-ES": "Novedades de la versión {v}:",
    "pt-BR": "Novidades na versão {v}:",
}
PLAY_LIMIT = 500
HEADING = re.compile(r"^##\s+(\d+(?:\.\d+)*)\s*(?:\|\s*(\d{4}-\d{2}-\d{2}))?\s*$")


def entries(locale):
    """The entries of a locale's history: a list of (version, [items]), newest first."""
    found = []
    for line in (ROOT / "distribution" / "changelog" / f"changelog-{locale}.md").read_text(encoding="utf-8").splitlines():
        heading = HEADING.match(line)
        if heading:
            found.append((heading.group(1), []))
        elif line.startswith("- ") and found:
            found[-1][1].append(line[2:].strip())
    return found


def notes(locale):
    version, items = entries(locale)[0]
    return LOCALES[locale].format(v=version) + "\n" + "\n".join("• " + item for item in items) + "\n"


def version_name():
    gradle = (ROOT / "app" / "build.gradle.kts").read_text(encoding="utf-8")
    return re.search(r'versionName\s*=\s*"([^"]+)"', gradle).group(1)


def main():
    check = "--check" in sys.argv[1:]
    problems = []
    versions = {locale: [v for v, _ in entries(locale)] for locale in LOCALES}
    reference = versions["en-US"]
    for locale, listed in versions.items():
        if not listed:
            problems.append(f"{locale}: the history has no entry")
        elif listed != reference:
            problems.append(f"{locale}: versions {listed} differ from en-US {reference}")
        elif listed[0] != version_name():
            problems.append(f"{locale}: the newest entry is {listed[0]}, but versionName is {version_name()}")
        elif any(not items for _, items in entries(locale)):
            problems.append(f"{locale}: an entry has no changes")
    if not problems:
        for locale in LOCALES:
            text = notes(locale)
            target = ROOT / "distribution" / "whatsnew" / f"whatsnew-{locale}"
            if len(text) > PLAY_LIMIT:
                problems.append(f"{locale}: {len(text)} characters, Google Play allows {PLAY_LIMIT}")
            elif check:
                if not target.exists() or target.read_text(encoding="utf-8") != text:
                    problems.append(f"{target.name} does not match the newest history entry: run python3 tools/whatsnew.py")
            else:
                target.write_text(text, encoding="utf-8", newline="\n")
    for problem in problems:
        print(f"::error::{problem}" if check else problem)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
