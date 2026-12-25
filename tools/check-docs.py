#!/usr/bin/env python3
import pathlib
import re
import sys
import textwrap

ROOT = pathlib.Path(__file__).resolve().parent.parent
SOURCES = [
    path.read_text().splitlines()
    for kind in ("*.kt", "*.java", "*.xml")
    for path in (ROOT / "samples/src").rglob(kind)
]
PAGES = [ROOT / "README.md", *sorted((ROOT / "docs").rglob("*.md"))]
FENCE = re.compile(r"^([ ]*)```(\w+)?([^\n]*)\n(.*?)^\1```", re.M | re.S)
CHECKED = {"kotlin", "java", "xml"}
LINK = re.compile(r"\]\(([^)#\s:]+)(?:#([^)\s]+))?\)|\]\(#([^)\s]+)\)")


def bare(lines):
    return textwrap.dedent("\n".join(line.rstrip() for line in lines)).splitlines()


def is_in_samples(piece):
    size = len(piece)
    return any(
        bare(lines[start:start + size]) == piece
        for lines in SOURCES
        for start in range(len(lines) - size + 1)
        if lines[start].strip() == piece[0].strip()
    )


def pieces_of(code):
    pieces = [[]]
    for line in textwrap.dedent(code).splitlines():
        if line.strip() == "// ...":
            pieces.append([])
        else:
            pieces[-1].append(line)
    for piece in pieces:
        while piece and not piece[0].strip():
            piece.pop(0)
        while piece and not piece[-1].strip():
            piece.pop()
    return [bare(piece) for piece in pieces if piece]


def anchors_of(path):
    text = FENCE.sub("", path.read_text())
    titles = re.findall(r"^#+ (.+)$", text, re.M)
    return {re.sub(r"[^\w\- ]", "", title.lower()).strip().replace(" ", "-") for title in titles}


problems = []
checked = 0
for page in PAGES:
    text = page.read_text()
    name = page.relative_to(ROOT)
    for match in FENCE.finditer(text):
        _, language, info, code = match.groups()
        if language not in CHECKED or "Signature" in info or ".kts" in info or "Manifest" in info or "strings.xml" in info:
            continue
        for piece in pieces_of(code):
            checked += 1
            if not is_in_samples(piece):
                line = text[:match.start()].count("\n") + 1
                problems.append(f"{name}:{line}: this code is not in samples: {piece[0]}")
    for match in LINK.finditer(FENCE.sub("", text)):
        file, anchor, own = match.groups()
        target = page if own else (page.parent / file).resolve()
        if not target.exists():
            problems.append(f"{name}: no file {file}")
        elif (anchor or own) and target.suffix == ".md" and (anchor or own) not in anchors_of(target):
            problems.append(f"{name}: no heading #{anchor or own} in {target.name}")

print("\n".join(problems) or f"{checked} pieces of code are in samples and every link leads somewhere")
sys.exit(bool(problems))
