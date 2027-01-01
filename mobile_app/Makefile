.PHONY: all ci test map-style format format-check lint check
# the targets share the build folder, and format must come before the checks
.NOTPARALLEL:

all: format format-check lint test

ci: format-check lint test

test:
	./gradlew testProdDebugUnitTest
	cd map_style && uv run --locked test_map_style.py

format:
	./gradlew spotlessApply
	cd map_style && uv run --locked ruff format

format-check:
	./gradlew spotlessCheck
	cd map_style && uv run --locked ruff format --check

lint:
	./gradlew :app:lintProdDebug
	cd map_style && uv run --locked ruff check

check: format-check lint

# writes the default map styles again, after a change in map_style/
map-style:
	cd map_style && uv run --locked generate.py ../app/src/main/assets/map file:///android_asset/map/
	cd map_style && uv run --locked test_map_style.py
