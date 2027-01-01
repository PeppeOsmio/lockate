# Map style

Makes the light and dark maps: OpenFreeMap's Liberty style with other colours. Layers, zooms, fonts
and the shapes of the icons stay Liberty's.

`make map-style` in `mobile_app/` writes the app's files again and tests them. They are committed, so
building the app needs no Python, but `make all` and `make ci` need [uv](https://docs.astral.sh/uv/)
to check them.

- `palettes.py`: the colours. Change them here.
- `style.py`: which colour each layer takes.
- `icons.py`: recolours the picture with the icons.
- `liberty/`: the copy of Liberty it starts from. To update it, download
  `https://tiles.openfreemap.org/styles/liberty` as `style.json`, and `https://tiles.openfreemap.org/sprites/ofm_f384/ofm@2x.json`
  and `.png` as `icons.json` and `icons.png`. The script stops if Liberty has a layer it has no
  colour for.

Liberty is [OpenFreeMap's](https://github.com/hyperknot/openfreemap-styles) fork of
[OSM Liberty](https://github.com/maputnik/osm-liberty): see `liberty/LICENSE.md`.
