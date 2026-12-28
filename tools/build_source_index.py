"""Build and verify the repository's Markdown and offline HTML indexes."""
from __future__ import annotations

import argparse
from datetime import date
from html import escape
import json
from pathlib import Path
import re
from urllib.parse import quote, unquote


ROOT = Path(__file__).resolve().parent.parent
INDEX_FILES = {"TABLE_OF_CONTENTS.md", "TABLE_OF_CONTENTS.html", "Mind_Map.canvas", "Folder_Index.json"}
IGNORED = {".git", "__pycache__", ".pytest_cache", ".gradle", ".idea", ".kotlin", "build", "data", "models", "libs", "temp"}
CATEGORIES = (
    (r"^android/app/src/(?:test|androidTest)/", "Android tests", "mobile, regression"),
    (r"^android/app/src/main/", "Android application", "mobile, source"),
    (r"^android/docs/|^android/.*\.md$", "Android guides", "mobile, release"),
    (r"^android/", "Android build", "Gradle, packaging"),
    (r"^aicallnotes/", "Desktop application", "Python, source"),
    (r"^tests/|^ACCEPTANCE_TESTS\.csv$", "Desktop tests", "Python, regression"),
    (r"^spec_[ab]/", "Specifications", "architecture, behavior"),
    (r"^\.github/", "Feedback", "issues, reporting"),
    (r"^docs/Simple_Setup", "Project guides", "setup, ChatGPT, Claude"),
    (r"^docs/", "Project guides", "Las Vegas, authorship"),
    (r"^licenses/|^LICENSE$|^NOTICE\.txt$", "Licensing", "copyright, dependencies"),
    (r"^tools/|^Folder_Index\.json$|^TABLE_OF_CONTENTS\.|^Mind_Map\.canvas$", "Repository index", "inventory, navigation"),
    (r"\.md$|\.html$", "Project guides", "setup, reference"),
    (r".", "Project tools", "configuration, local workflow"),
)


def category(path: str) -> tuple[str, str]:
    return next((name, tags) for rule, name, tags in CATEGORIES if re.search(rule, path))


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--check", action="store_true")
    args = cli.parse_args()
    inventory = {
        file.relative_to(ROOT).as_posix() for file in ROOT.rglob("*")
        if file.is_file() and not file.is_symlink()
        and not IGNORED.intersection(file.relative_to(ROOT).parts)
    } | INDEX_FILES
    files = [{"path": path, "category": category(path)[0], "tags": category(path)[1]} for path in sorted(inventory)]
    assert len(files) == len(inventory)
    nodes = [
        {"id":"project","type":"file","file":"README.md","x":0,"y":60,"width":220,"height":95},
        {"id":"android","type":"file","file":"android/README.md","x":310,"y":-60,"width":245,"height":95},
        {"id":"release","type":"file","file":"android/docs/releases/v2.3.0.md","x":310,"y":60,"width":245,"height":95},
        {"id":"desktop","type":"file","file":"INSTALL.md","x":310,"y":180,"width":245,"height":95},
        {"id":"las_vegas","type":"file","file":"docs/Las_Vegas_Use.md","x":310,"y":300,"width":245,"height":95},
        {"id":"simple_setup","type":"file","file":"docs/Simple_Setup.md","x":310,"y":420,"width":245,"height":95},
    ]
    assert {node["file"] for node in nodes} <= inventory
    canvas = {"nodes":nodes,"edges":[{"id":"map"+str(i),"fromNode":"project","fromSide":"right",
              "toNode":node["id"],"toSide":"left"} for i,node in enumerate(nodes[1:],1)]}
    md = f"# AI Call Notes source and documentation index\n\nAudit {date.today()}. {len(files)} categorized files.\n\n"
    md += "| File | Category | Tags |\n| --- | --- | --- |\n"
    html_rows = []
    for item in files:
        path = item["path"]
        link = quote(path, safe="/._-")
        assert unquote(link) == path
        md += f"| [{path}]({link}) | {item['category']} | {item['tags']} |\n"
        html_rows.append(f'<tr><td><a href="{link}">{escape(path)}</a></td><td>{escape(item["category"])}</td><td>{escape(item["tags"])}</td></tr>')
    diagram = """<svg viewBox="0 0 600 296" role="img" aria-label="Project links to Android, release, desktop, Las Vegas and simple setup documentation">
<path d="M188 88H320M320 28V268M320 28H405M320 88H405M320 148H405M320 208H405M320 268H405" fill="none" stroke="currentColor"/>
<g fill="Canvas" stroke="currentColor"><rect x="18" y="62" width="170" height="52" rx="8"/><rect x="405" y="7" width="170" height="42" rx="8"/>
<rect x="405" y="67" width="170" height="42" rx="8"/><rect x="405" y="127" width="170" height="42" rx="8"/>
<rect x="405" y="187" width="170" height="42" rx="8"/><rect x="405" y="247" width="170" height="42" rx="8"/></g>
<g fill="currentColor" text-anchor="middle"><text x="103" y="94">Project overview</text><text x="490" y="33">Android guide</text>
<text x="490" y="93">Release evidence</text><text x="490" y="153">Desktop setup</text><text x="490" y="213">Las Vegas use</text><text x="490" y="273">Simple setup</text></g></svg>"""
    html = f"""<!doctype html>
<html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>AI Call Notes source and documentation index</title>
<style>:root{{color-scheme:light dark}}body{{margin:0;font:1rem/1.6 system-ui;background:Canvas;color:CanvasText}}
main{{max-width:900px;margin:auto;padding:clamp(16px,5vw,45px)}}table{{width:100%;border-collapse:collapse}}
td,th{{padding:.45rem;border-bottom:1px solid GrayText;text-align:left;overflow-wrap:anywhere}}
svg{{width:100%;max-width:620px}}h1{{font-size:clamp(1.8rem,5vw,3rem);line-height:1.13}}</style>
<main><h1>AI Call Notes source and documentation index</h1><p>Audit {date.today()}. {len(files)} categorized files.</p>
{diagram}<table><thead><tr><th>File</th><th>Category</th><th>Tags</th></tr></thead>
<tbody>{''.join(html_rows)}</tbody></table></main></html>
"""
    outputs = {
        "TABLE_OF_CONTENTS.md": md,
        "TABLE_OF_CONTENTS.html": html,
        "Mind_Map.canvas": json.dumps(canvas, indent=2)+"\n",
        "Folder_Index.json": json.dumps({"audit_date":date.today().isoformat(),"files":files}, indent=2)+"\n",
    }
    for path, content in outputs.items():
        output = ROOT/path
        if args.check:
            assert output.read_bytes() == content.encode(), f"Stale index: {path}"
        else:
            output.write_bytes(content.encode())
    print(f"Verified {len(files)} indexed paths and four generated index files.")


if __name__ == "__main__":
    main()
