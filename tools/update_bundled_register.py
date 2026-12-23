"""
Refreshes app/src/main/assets/register_hu.json, the national cave register's list shipped
inside the APK. Run before cutting a release, next to update_bundled_caves.py:

    python tools/update_bundled_register.py

One request: the register's search returns every cave when no filter is set. Must produce the
same shape as CaveRegister.kt's RegisterFile, which also parses the live page on the phone.
"""
import html
import json
import pathlib
import re
import time
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "app" / "src" / "main" / "assets" / "register_hu.json"
URL = ("https://termeszetvedelem.hu/wp-admin/admin-ajax.php"
       "?action=searchTypeFilter&type=orszagos-barlangnyilvantartas")


def number(text):
    value = float(text or 0)
    return value if value > 0 else None


def main():
    request = urllib.request.Request(URL, headers={"User-Agent": "lakatosmap-build/0.1 (bundled cave register)"})
    with urllib.request.urlopen(request, timeout=120) as response:
        page = response.read().decode("utf-8")

    caves = []
    for row in re.findall(r"(?s)<tr class='item'>(.*?)</tr>", page):
        c = [html.unescape(re.sub(r"<[^>]+>", "", cell)).strip() for cell in re.findall(r"(?s)<td[^>]*>(.*?)</td>", row)]
        cave = {
            "ref": c[1], "name": c[2], "lengthM": number(c[3]), "verticalM": number(c[4]),
            "depthM": number(c[5]), "settlement": c[8], "protection": c[9],
            "access": [a.strip() for a in c[10].split(";") if a.strip()],
        }
        caves.append({k: v for k, v in cave.items() if v not in (None, "", [])})

    expected = int(re.search(r"<span>(\d+) találat", page).group(1))
    if len(caves) != expected:
        raise SystemExit(f"Parsed {len(caves)} caves but the register reports {expected}; page layout changed?")

    OUT.write_text(
        json.dumps({"generatedAtMs": int(time.time() * 1000), "caves": caves}, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )
    print(f"{len(caves)} caves -> {OUT.relative_to(ROOT)} ({OUT.stat().st_size // 1024} kB)")


if __name__ == "__main__":
    main()
