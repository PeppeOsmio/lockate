"""Small helpers for `#rrggbb` colours."""

type Rgb = tuple[float, float, float]


def to_rgb(color: str) -> Rgb:
    return int(color[1:3], 16), int(color[3:5], 16), int(color[5:7], 16)


def to_bytes(rgb: Rgb) -> tuple[int, int, int]:
    red, green, blue = (int(min(max(channel, 0), 255) + 0.5) for channel in rgb)
    return red, green, blue


def to_hex(rgb: Rgb) -> str:
    return "#" + bytes(to_bytes(rgb)).hex()


def mix(start: Rgb, end: Rgb, amount: float) -> Rgb:
    """`start` when amount is 0, `end` when it's 1."""
    red, green, blue = (a + (b - a) * amount for a, b in zip(start, end, strict=True))
    return red, green, blue


def seen_through(wanted: str, opacity: float, ground: str) -> str:
    """The colour that looks like `wanted` when drawn on `ground` with this opacity."""
    return to_hex(mix(to_rgb(ground), to_rgb(wanted), 1 / opacity))
