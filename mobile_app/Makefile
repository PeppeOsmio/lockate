.PHONY: all ci test format format-check lint check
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
