"""Gives Liberty's layers the colours of a palette, and changes nothing that is drawn."""

import copy
import re
from typing import Any

from colors import seen_through
from palettes import ICON_KINDS, Palette

type Json = dict[str, Any]


class UnknownLayerError(Exception):
    """Liberty has a layer we have no colour for: add it here."""


def recolor_style(liberty: Json, palette: Palette, theme: str, icons_url: str) -> Json:
    style = copy.deepcopy(liberty)
    style["name"] = f"Lockate {theme}"
    style["sprite"] = icons_url
    # On iOS, sources with the same name in both styles keep the icons of the previous one when the
    # theme changes with the map open
    style["sources"] = {
        source_name(source, theme): content for source, content in style["sources"].items()
    }
    for layer in style["layers"]:
        if "source" in layer:
            layer["source"] = source_name(layer["source"], theme)
        colors = layer_colors(layer, palette)
        if colors:
            layer.setdefault("paint", {}).update(colors)
    return style


def source_name(liberty_name: str, theme: str) -> str:
    return f"{liberty_name}-{theme}"


def layer_colors(layer: Json, palette: Palette) -> Json:
    match layer["type"]:
        case "background":
            return {"background-color": background_color(palette)}
        case "raster":
            return palette.relief
        case "fill-extrusion":
            return {"fill-extrusion-color": palette.building_3d}
        case "fill":
            return fill_colors(layer, palette)
        case "line":
            return {"line-color": line_color(layer["id"], palette)}
        case "symbol":
            return symbol_colors(layer["id"], palette)
    raise UnknownLayerError(layer["id"])


def background_color(palette: Palette) -> list:
    return by_zoom(
        (6, palette.countryside_far),
        (8, palette.countryside),
        (10, palette.countryside),
        (12, palette.land),
    )


def fill_colors(layer: Json, palette: Palette) -> Json:
    layer_id, paint = layer["id"], layer["paint"]
    if "fill-pattern" in paint:
        return {}  # drawn with a picture, which is among the icons

    # Liberty draws some of these see-through
    def on_land(color: str, opacity: float) -> str:
        return seen_through(color, opacity, palette.land)

    fills = {
        "park": on_land(palette.park, 0.7),
        # see-through when far, or towns are patches on the countryside
        "landuse_residential": by_zoom((6, palette.land + "40"), (9, palette.land)),
        "landcover_wood": on_land(palette.countryside, 0.4),
        "landcover_grass": on_land(palette.park, 0.3),
        "landcover_ice": palette.paved,
        "landcover_sand": palette.sand,
        "landuse_pitch": palette.park,
        "landuse_track": palette.park,
        "landuse_cemetery": palette.countryside,
        "landuse_hospital": palette.hospital,
        "landuse_school": palette.paved,
        "water": water_color(palette),
        "aeroway_fill": on_land(palette.airport, 0.7),
        "building": palette.building,
    }
    if layer_id not in fills:
        raise UnknownLayerError(layer_id)
    colors = {"fill-color": fills[layer_id]}
    if "fill-outline-color" in paint:
        is_building = layer_id == "building"
        colors["fill-outline-color"] = palette.building_edge if is_building else palette.park_edge
    return colors


def line_color(layer_id: str, palette: Palette) -> str | list:
    is_edge = layer_id.endswith("_casing")
    if layer_id == "park_outline":
        return palette.park_edge
    if layer_id.startswith("waterway_"):
        return palette.water
    if layer_id.startswith("aeroway_"):
        return palette.runway
    if layer_id == "boundary_3":
        return palette.region_border
    if layer_id.startswith("boundary_"):
        return palette.country_border
    if "_rail" in layer_id:
        return palette.rail
    if "_path_" in layer_id:
        return palette.land if is_edge else palette.path
    if re.search("motorway|trunk", layer_id):
        if is_edge:
            return by_zoom((7, palette.main_road_far), (10, palette.main_road_edge))
        far, middle, near = palette.main_road
        return by_zoom((7, palette.main_road_far), (9, far), (12, middle), (14, near))
    if re.search("minor|street|service", layer_id) and is_edge:
        return by_zoom((12, palette.road_far), (13, palette.road), (14, palette.road_edge))
    if re.search("minor|street|service|secondary|link", layer_id):
        if is_edge:
            return by_zoom((10, palette.road_far), (13, palette.road_edge))
        return by_zoom((9, palette.road_far), (12, palette.road), (16, palette.road_near))
    raise UnknownLayerError(layer_id)


def symbol_colors(layer_id: str, palette: Palette) -> Json:
    if layer_id.startswith("road_one_way_arrow"):
        return {}  # the arrow is an icon
    if "shield" in layer_id:
        # the American ones keep their colours, like their icons
        is_recolored = layer_id == "highway-shield-non-us" and palette.road_number
        return {"text-color": palette.main_road_name} if is_recolored else {}
    is_water = layer_id.startswith("water")
    return {
        "text-color": name_color(layer_id, palette),
        "text-halo-color": water_color(palette) if is_water else palette.halo,
    }


def name_color(layer_id: str, palette: Palette) -> str | list:
    names = {
        "poi_transit": palette.icon_name["transit"],
        "airport": palette.icon_name["transit"],
        "highway-name-major": palette.main_road_name,
        "highway-name-minor": palette.road_name,
        "highway-name-path": palette.path_name,
        "label_other": palette.district_name,
        "label_state": palette.district_name,
    }
    if layer_id in names:
        return names[layer_id]
    if layer_id.startswith("water"):
        return palette.water_name
    if layer_id.startswith("poi_r"):
        return by_icon_kind(palette)
    if layer_id.startswith("label_"):
        return palette.city_name
    raise UnknownLayerError(layer_id)


def water_color(palette: Palette) -> list:
    return by_zoom((6, palette.water_far), (9, palette.water))


def by_zoom(*stops: tuple[int, str]) -> list:
    """A colour that changes gradually between the given zooms."""
    return ["interpolate", ["linear"], ["zoom"], *(value for stop in stops for value in stop)]


def by_icon_kind(palette: Palette) -> list:
    cases = [
        part for kind, icons in ICON_KINDS.items() for part in (icons, palette.icon_name[kind])
    ]
    return ["match", ["get", "class"], *cases, palette.icon_name["other"]]
