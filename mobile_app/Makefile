.PHONY: all ci test map-style format format-check lint check
# the targets share the build folder, and format must come before the checks
.NOTPARALLEL:

all: format format-check lint test

ci: format-check lint test

test:
	./gradlew testProdDebugUnitTest

format:
	./gradlew spotlessApply

format-check:
	./gradlew spotlessCheck

lint:
	./gradlew :app:lintProdDebug

check: format-check lint

# writes the default map styles again, after a change in map_style/
map-style:
	cd map_style && uv run test_map_style.py
	cd map_style && uv run generate.py ../app/src/main/assets/map file:///android_asset/map/
