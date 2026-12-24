"""Writes the release notes. The website shows the bullets under "What's new"."""

import json
import re
import subprocess
import sys
from pathlib import Path

NEWS = Path("ci/whats-new.json")


def git(*args):
    return subprocess.check_output(["git", *args], text=True)


def entries_since(previous_tag):
    current = json.loads(NEWS.read_text(encoding="utf-8"))
    if not previous_tag:
        return current
    there = git("ls-tree", "--name-only", previous_tag, "--", str(NEWS))
    previous = json.loads(git("show", f"{previous_tag}:{NEWS}")) if there else []
    if current and current != previous:
        return current
    # Nothing new was written up, as when only libraries were updated, so the commits speak for themselves.
    subjects = git("log", "--no-merges", "--format=%s", f"{previous_tag}..HEAD").splitlines()
    titles = dict.fromkeys(re.sub(r" \(#\d+\)$", "", s) for s in subjects)
    return [{"title": t, "body": ""} for t in titles] or [{"title": "Rebuilt from the same source", "body": ""}]


def main():
    previous_tag, out = sys.argv[1:]
    bullets = [f"- **{e['title']}** — {e['body']}" if e["body"] else f"- {e['title']}" for e in entries_since(previous_tag)]
    text = "## What's new\n\n" + "\n".join(bullets)
    text += "\n\nInstall CuttleNotes.apk below, or let Cuttle Apps (formerly Shoal) install and update it for you. Squill.apk is the same file under its old name. Free software under the GPL-3.0.\n"
    Path(out).write_text(text, encoding="utf-8")


if __name__ == "__main__":
    main()
