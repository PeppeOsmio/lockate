import json
import tempfile
import unittest
from pathlib import Path

from PIL import Image

from generate import LIBERTY, generate
from palettes import LIGHT, PALETTES
from style import UnknownLayerError, layer_colors

MOBILE_APP = Path(__file__).resolve().parent.parent
# as in the Makefile
ASSETS = MOBILE_APP / "app/src/main/assets/map"
ICONS_BASE_URL = "file:///android_asset/map/"
RELIEF = {"raster-brightness-max", "raster-saturation"}


def without_colors(layer: dict, theme: str | None = None) -> dict:
    paint = {
        key: value
        for key, value in layer.get("paint", {}).items()
        if not key.endswith("-color") and key not in RELIEF
    }
    result = {**layer, "paint": paint}
    if theme and "source" in layer:
        result["source"] = layer["source"].removesuffix(f"-{theme}")
    return result


def same_picture(one: Path, other: Path) -> bool:
    # the same pixels can be compressed in different ways
    with Image.open(one) as a, Image.open(other) as b:
        return a.size == b.size and a.convert("RGBA").tobytes() == b.convert("RGBA").tobytes()


class GeneratedFilesTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        folder = tempfile.TemporaryDirectory()
        cls.addClassCleanup(folder.cleanup)
        cls.output = Path(folder.name)
        generate(cls.output, "https://example.com/map/")
        cls.liberty = json.loads((LIBERTY / "style.json").read_text())

    def test_only_the_colours_differ_from_liberty(self):
        for theme in PALETTES:
            with self.subTest(theme):
                style = json.loads((self.output / f"map-{theme}.json").read_text())
                self.assertEqual(
                    [without_colors(layer) for layer in self.liberty["layers"]],
                    [without_colors(layer, theme) for layer in style["layers"]],
                )
                changed = {key for key in style if style[key] != self.liberty.get(key)}
                self.assertEqual({"layers", "name", "sources", "sprite"}, changed)
                self.assertEqual(self.liberty.keys() | {"name"}, style.keys())

    def test_the_themes_share_no_source_name(self):
        names = []
        for theme in PALETTES:
            style = json.loads((self.output / f"map-{theme}.json").read_text())
            self.assertEqual(
                list(self.liberty["sources"].values()), list(style["sources"].values())
            )
            used = {layer["source"] for layer in style["layers"] if "source" in layer}
            self.assertEqual(style["sources"].keys(), used)
            names += style["sources"]
        self.assertEqual(len(names), len(set(names)))

    def test_the_app_has_the_files_this_script_makes(self):
        with tempfile.TemporaryDirectory() as fresh:
            generate(Path(fresh), ICONS_BASE_URL)
            for expected in Path(fresh).iterdir():
                committed = ASSETS / expected.name
                is_same = (
                    same_picture(expected, committed)
                    if expected.suffix == ".png"
                    else expected.read_text() == committed.read_text()
                )
                self.assertTrue(is_same, f"{committed.name} is old: run `make map-style`")

    def test_icons_keep_their_shape_and_position(self):
        original = Image.open(LIBERTY / "icons.png").convert("RGBA")
        positions = json.loads((LIBERTY / "icons.json").read_text())
        for theme in PALETTES:
            for density in ("", "@2x"):
                with self.subTest(theme, density=density):
                    path = self.output / f"map-icons-{theme}{density}"
                    icons = Image.open(f"{path}.png")
                    self.assertEqual(original.size, icons.size)
                    self.assertEqual(
                        original.getchannel("A").tobytes(), icons.getchannel("A").tobytes()
                    )
                    self.assertEqual(positions, json.loads(Path(f"{path}.json").read_text()))

    def test_styles_point_to_their_icons(self):
        for theme in PALETTES:
            style = json.loads((self.output / f"map-{theme}.json").read_text())
            self.assertEqual(f"https://example.com/map/map-icons-{theme}", style["sprite"])


class UnknownLayerTest(unittest.TestCase):
    def test_a_layer_without_a_colour_stops_the_script(self):
        for kind in ("fill", "line", "symbol", "heatmap"):
            with self.subTest(kind), self.assertRaises(UnknownLayerError):
                layer_colors({"id": "new", "type": kind, "paint": {}}, LIGHT)


if __name__ == "__main__":
    unittest.main()
