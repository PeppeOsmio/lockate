"""Recolours Liberty's icons, which are all in one picture.

Every pixel keeps its transparency, so the icons keep their shape.
"""

import math
import re
from typing import Any

from PIL import Image

from colors import mix, to_bytes, to_rgb
from palettes import ICON_KINDS, Palette

type Pixel = tuple[int, int, int, int]

KIND_OF_ICON = {icon: kind for kind, icons in ICON_KINDS.items() for icon in icons}


def recolor_icons(sheet: Image.Image, positions: dict[str, Any], palette: Palette) -> Image.Image:
    sheet = sheet.convert("RGBA")
    result = sheet.copy()
    for name, spot in positions.items():
        corner = spot["x"], spot["y"]
        icon = sheet.crop((*corner, corner[0] + spot["width"], corner[1] + spot["height"]))
        result.paste(recolor_icon(name, icon, palette), corner)
    return result


def recolor_icon(name: str, icon: Image.Image, palette: Palette) -> Image.Image:
    if name.startswith("us-"):
        return icon  # American road signs
    if re.fullmatch(r"(road|default)_\d", name):
        return two_tones(icon, *palette.road_number) if palette.road_number else icon
    if name == "pedestrian_polygon":
        return two_tones(icon, palette.paved, palette.building_edge)
    if name == "wetland_bg_11":
        return two_tones(icon, palette.countryside, palette.park_edge)
    if name == "arrow":
        return one_tone(icon, palette.one_way_arrow)
    if name == "circle_11_black":
        return one_tone(icon, palette.city_name)

    kind = KIND_OF_ICON.get(name.removesuffix("_11"), "other")
    disc = palette.icon_disc[kind]
    if is_blue_square(icon):
        return blue_square(icon, disc, palette.icon_drawing)
    if is_white_disc(icon):
        return white_disc(icon, disc, palette)
    return one_tone(icon, disc)


def one_tone(icon: Image.Image, color: str) -> Image.Image:
    return with_colors(icon, [to_rgb(color)] * (icon.width * icon.height))


def two_tones(icon: Image.Image, light: str, dark: str) -> Image.Image:
    """The icon's lightest pixels become `light`, its darkest `dark`, the others in between."""
    pixels = pixels_of(icon)
    visible = [brightness(pixel) for pixel in pixels if pixel[3] > 20]
    darkest, lightest = min(visible), max(visible)
    span = lightest - darkest
    if span < 1:
        return one_tone(icon, dark)
    return with_colors(
        icon,
        [
            mix(to_rgb(light), to_rgb(dark), clamp((lightest - brightness(pixel)) / span))
            for pixel in pixels
        ],
    )


def is_blue_square(icon: Image.Image) -> bool:
    """A white drawing on a blue square, as for stations and car parks."""
    red, _, blue, alpha = icon.getpixel((3, 3))
    return alpha > 200 and blue > 230 and red < 120


def blue_square(icon: Image.Image, background: str, drawing: str) -> Image.Image:
    blue_red = icon.getpixel((3, 3))[0]
    return with_colors(
        icon,
        [
            # the blue has little red and the white has all of it
            mix(to_rgb(background), to_rgb(drawing), clamp((red - blue_red) / (255 - blue_red)))
            for red, _, _, _ in pixels_of(icon)
        ],
    )


def is_white_disc(icon: Image.Image) -> bool:
    """A coloured drawing on a white disc, as for most places."""
    if icon.width != icon.height:
        return False
    *top, top_alpha = icon.getpixel((icon.width // 2, 4))
    corner_alpha = icon.getpixel((3, 3))[3]
    return top_alpha > 200 and min(top) > 225 and corner_alpha < 60


def white_disc(icon: Image.Image, disc: str, palette: Palette) -> Image.Image:
    """Turns it inside out: the disc takes the colour, the drawing and the rim are plain."""
    pixels = pixels_of(icon)
    radius = icon.width / 2
    distances = [
        math.hypot(x - radius + 0.5, y - radius + 0.5)
        for y in range(icon.height)
        for x in range(icon.width)
    ]
    drawing_strongest = min(
        min(pixel[:3])
        for pixel, distance in zip(pixels, distances, strict=True)
        if distance < radius - 5
    )

    def color_at(pixel: Pixel, distance: float):
        is_inside = distance < radius - 4
        strength = (255 - min(pixel[:3])) / (255 - drawing_strongest) if is_inside else 0
        inside = mix(to_rgb(disc), to_rgb(palette.icon_drawing), clamp(strength))
        return mix(to_rgb(palette.icon_rim), inside, clamp(radius - 2.5 - distance))

    return with_colors(icon, map(color_at, pixels, distances))


def pixels_of(icon: Image.Image) -> list[Pixel]:
    data = icon.tobytes()
    return [tuple(data[start : start + 4]) for start in range(0, len(data), 4)]


def with_colors(icon: Image.Image, colors) -> Image.Image:
    data = b"".join(
        bytes((*to_bytes(color), pixel[3]))
        for color, pixel in zip(colors, pixels_of(icon), strict=True)
    )
    return Image.frombytes("RGBA", icon.size, data)


def brightness(pixel: Pixel) -> float:
    return sum(pixel[:3]) / 3


def clamp(value: float) -> float:
    return max(0, min(1, value))
