"""Writes the light and dark map styles, with their icons. See README.md."""

import argparse
import json
import shutil
from pathlib import Path

from PIL import Image

from icons import recolor_icons
from palettes import PALETTES
from style import recolor_style

LIBERTY = Path(__file__).parent / "liberty"


def generate(output: Path, icons_base_url: str) -> None:
    liberty = json.loads((LIBERTY / "style.json").read_text())
    positions = json.loads((LIBERTY / "icons.json").read_text())
    sheet = Image.open(LIBERTY / "icons.png")
    output.mkdir(parents=True, exist_ok=True)

    # Liberty's licence asks to go wherever the style goes, so into the apps too
    shutil.copyfile(LIBERTY / "LICENSE.md", output / "map-license.md")
    for theme, palette in PALETTES.items():
        icons_name = f"map-icons-{theme}"
        icons_url = f"{icons_base_url}{icons_name}"
        style = recolor_style(liberty, palette, theme, icons_url)
        write_json(output / f"map-{theme}.json", style)

        icons = recolor_icons(sheet, positions, palette)
        # MapLibre asks for "@2x" on the screens of phones, and for the plain name on others
        for density in ("", "@2x"):
            write_json(output / f"{icons_name}{density}.json", positions)
            icons.save(output / f"{icons_name}{density}.png", optimize=True)


def write_json(path: Path, content: dict) -> None:
    path.write_text(json.dumps(content, ensure_ascii=False, separators=(",", ":")) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, help="folder to write the files to")
    parser.add_argument(
        "icons_base_url",
        help="address the app reads that folder at, up to the last slash, written in the styles",
    )
    arguments = parser.parse_args()
    generate(arguments.output, arguments.icons_base_url)
