"""Запуск: python -m referral_hunter notifications.jsonl"""

import argparse
import sys
from pathlib import Path

from .analyze import analyze
from .catcher import read_export
from .message import render
from .store import Store


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(
        prog="referral_hunter", description="Ищет раздачи в файле из приложения Referral Catcher."
    )
    parser.add_argument("export", type=Path, help="файл notifications.jsonl")
    parser.add_argument("--db", type=Path, default=Path("found.db"), help="где помнить находки")
    args = parser.parse_args(argv)
    if not args.export.is_file():
        parser.error(f"файл не найден: {args.export}")

    with args.export.open(encoding="utf-8") as lines, Store(args.db) as store:
        fresh = []
        for post in read_export(lines):
            finding = analyze(post)
            if finding and (new := store.only_new(finding)):
                store.save(new)
                fresh.append(new)

    fresh.sort(key=lambda f: f.priority)
    print("\n\n———\n\n".join(render(f) for f in fresh) or "Новых находок нет.")


if __name__ == "__main__":
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    main()
