"""The colours of the light and dark maps. To change a colour of the map, change it here."""

from dataclasses import dataclass

# The icons of each kind share a colour. An icon that isn't listed is of the kind "other".
ICON_KINDS = {
    "food": [
        "restaurant", "cafe", "bar", "beer", "fast_food", "bakery", "ice_cream", "alcohol_shop",
        "sushi",
    ],
    "shop": [
        "shop", "grocery", "clothing_store", "butcher", "hairdresser", "laundry", "gift",
        "florist", "furniture",
    ],
    "lodging": ["lodging"],
    "sight": [
        "museum", "art_gallery", "attraction", "castle", "monument", "theatre", "cinema", "zoo",
        "aquarium", "amusement_park", "music",
    ],
    "health": ["hospital", "pharmacy", "doctors", "dentist", "veterinary"],
    "green": [
        "park", "garden", "golf", "pitch", "playground", "campsite", "dog_park", "cemetery",
        "stadium", "swimming", "tennis", "soccer", "basketball",
    ],
    "transit": [
        "entrance", "railway", "railway_light", "railway_metro", "bus", "ferry", "harbor",
        "aerialway", "airport", "airfield", "heliport", "parking", "parking_garage", "fuel", "car",
    ],
}  # fmt: skip


@dataclass(frozen=True, kw_only=True)
class Palette:
    # Ground. "far" is the colour when zoomed out
    land: str
    countryside: str
    countryside_far: str
    park: str
    park_edge: str
    water: str
    water_far: str
    sand: str
    paved: str
    hospital: str
    airport: str
    runway: str

    building: str
    building_edge: str
    # The map's light brightens 3D buildings: this one ends up looking like `building`
    building_3d: str

    # Roads, from far to near
    road_far: str
    road: str
    road_near: str
    road_edge: str
    main_road_far: str
    main_road: tuple[str, str, str]
    main_road_edge: str
    path: str
    rail: str
    one_way_arrow: str

    country_border: str
    region_border: str

    # Names
    halo: str
    city_name: str
    district_name: str
    main_road_name: str
    road_name: str
    path_name: str
    water_name: str

    # Icons, by kind: the disc and the name next to it
    icon_disc: dict[str, str]
    icon_name: dict[str, str]
    icon_rim: str
    icon_drawing: str
    # Background and border of the road numbers, None to leave them as they are
    road_number: tuple[str, str] | None

    # Changes to the picture of the mountains, which has colours of its own
    relief: dict[str, float]


LIGHT = Palette(
    land="#f7f7f7",
    countryside="#d3f8e2",
    countryside_far="#c2efdb",
    park="#c3f1d5",
    park_edge="#9fdcb8",
    water="#90daee",
    water_far="#78d5ea",
    sand="#f5f0e5",
    paved="#f1f0f0",
    hospital="#fce8e6",
    airport="#d5e0f6",
    runway="#abbcd6",
    building="#e8e9ed",
    building_edge="#d6d9e6",
    building_3d="#dddee4",
    road_far="#d3dae1",
    road="#d8e0e7",
    road_near="#cbd9e6",
    road_edge="#bfccda",
    main_road_far="#99b6d1",
    main_road=("#abbcd6", "#9bb0cb", "#8ba5c1"),
    main_road_edge="#7090b2",
    path="#d3dce6",
    rail="#d6d9e6",
    one_way_arrow="#7f8a96",
    country_border="#313638",
    region_border="#a7abb5",
    halo="#fdfdfd",
    city_name="#2f3034",
    district_name="#2f3034",
    main_road_name="#5d7087",
    road_name="#505e6c",
    path_name="#7f8a96",
    water_name="#0c7e94",
    icon_disc={
        "food": "#ff8126",
        "shop": "#0597ff",
        "lodging": "#f848c7",
        "sight": "#b56aff",
        "health": "#f74a55",
        "green": "#34a06c",
        "transit": "#4a6276",
        "other": "#78909c",
    },
    icon_name={
        "food": "#d65900",
        "shop": "#1a73e8",
        "lodging": "#c4249a",
        "sight": "#8242d3",
        "health": "#dc3b45",
        "green": "#19865f",
        "transit": "#3b5162",
        "other": "#546e7a",
    },
    icon_rim="#ffffff",
    icon_drawing="#ffffff",
    road_number=None,
    relief={},
)

DARK = Palette(
    land="#1c2a40",
    countryside="#133949",
    countryside_far="#1c4854",
    park="#144a57",
    park_edge="#1f6a78",
    water="#00102e",
    water_far="#00102e",
    sand="#2c3246",
    paved="#202e44",
    hospital="#3d3d57",
    airport="#2e476d",
    runway="#405d82",
    building="#213d69",
    building_edge="#1d273a",
    building_3d="#122a4e",
    road_far="#27364a",
    road="#3e5a77",
    road_near="#3e5a77",
    road_edge="#1d273a",
    main_road_far="#4f728d",
    main_road=("#405d82", "#47688a", "#47688a"),
    main_road_edge="#131b27",
    path="#334961",
    rail="#334961",
    one_way_arrow="#5d6a7a",
    country_border="#929ba0",
    region_border="#6d7b98",
    halo="#1a1d23",
    city_name="#f0f2f5",
    district_name="#b5bfcd",
    main_road_name="#c4ccd7",
    road_name="#9aa0a6",
    path_name="#8a96a8",
    water_name="#8ab4f8",
    icon_disc={
        "food": "#f0b178",
        "shop": "#74bcff",
        "lodging": "#ed9ecf",
        "sight": "#d998f7",
        "health": "#ff8f97",
        "green": "#82c9a0",
        "transit": "#c8c8c8",
        "other": "#9cbbc9",
    },
    icon_name={
        "food": "#dfa46e",
        "shop": "#68aff0",
        "lodging": "#ed9ecf",
        "sight": "#c493db",
        "health": "#ff8e95",
        "green": "#82b891",
        "transit": "#c8c8c8",
        "other": "#859ca8",
    },
    icon_rim="#6d7b98",
    icon_drawing="#191a1c",
    road_number=("#23314f", "#6d7b98"),
    relief={"raster-brightness-max": 0.3, "raster-saturation": -0.4},
)

PALETTES = {"light": LIGHT, "dark": DARK}
