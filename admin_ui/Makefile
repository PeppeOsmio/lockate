.PHONY: all test format format-check lint check ci build
# the targets share the build folder, and format must come before the checks
.NOTPARALLEL:

all: format format-check lint test

test:
	yarn tsc -b
	yarn test

format:
	yarn prettier --write src

format-check:
	yarn prettier --check src

lint:
	yarn lint

check: format-check lint

ci: format-check lint test

build:
	yarn build
