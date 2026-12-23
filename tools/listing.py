"""Checks the Play Store listing texts in distribution/listing (see CLAUDE.md, "Every pull request").

Each of the six languages has title.txt (at most 30 characters), short_description.txt (80) and
full_description.txt (4000), the limits of the Play Console. The texts are entered in the Play
Console by hand for now; this keeps them complete and within the limits.

    python tools/listing.py          prints the lengths
    python tools/listing.py --check  fails if a file is missing or too long
"""
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent / "distribution" / "listing"
LOCALES = ["en-US", "de-DE", "fr-FR", "it-IT", "es-ES", "pt-BR"]
LIMITS = {"title.txt": 30, "short_description.txt": 80, "full_description.txt": 4000}


def main() -> int:
    check = "--check" in sys.argv
    problems = []
    for locale in LOCALES:
        for name, limit in LIMITS.items():
            path = ROOT / locale / name
            if not path.exists():
                problems.append(f"{locale}/{name} is missing")
                continue
            text = path.read_text(encoding="utf-8").strip()
            if not text:
                problems.append(f"{locale}/{name} is empty")
            if len(text) > limit:
                problems.append(f"{locale}/{name} has {len(text)} characters, at most {limit}")
            if not check:
                print(f"{locale}/{name}: {len(text)}/{limit}")
    for p in problems:
        print(p, file=sys.stderr)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
