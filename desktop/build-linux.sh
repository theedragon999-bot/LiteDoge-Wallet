#!/usr/bin/env bash
#
# Build the LiteDoge node, CLI and web wallet for Linux x64, then make a
# ready-to-run package. This script uses the local depends tree.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PREFIX="${ROOT}/depends/x86_64-pc-linux-gnu"
BUILD_DIR="${BUILD_DIR:-${ROOT}/build-linux}"
DIST="${ROOT}/dist/LiteDoge-Linux-x86_64"
JOBS="${JOBS:-$(getconf _NPROCESSORS_ONLN 2>/dev/null || echo 2)}"

if [[ ! -f "${PREFIX}/share/config.site" ]]; then
    echo "error: Linux depends tree not found: ${PREFIX}" >&2
    echo "Run: make -C depends HOST=x86_64-pc-linux-gnu" >&2
    exit 1
fi

export PATH="${ROOT}/.tools/bin:${ROOT}/.deps/usr/bin:${PATH}"

mkdir -p "${BUILD_DIR}"
if [[ ! -f "${BUILD_DIR}/Makefile" ]]; then
    (
        cd "${BUILD_DIR}"
        CONFIG_SITE="${PREFIX}/share/config.site" \
        "${ROOT}/configure" --prefix="${PREFIX}" \
            --disable-bench --disable-tests --without-gui --disable-zmq \
            --without-miniupnpc --without-natpmp --disable-fuzz-binary \
            --with-sqlite=yes
    )
fi

# Build the two programs one at a time. The upstream Makefile can race on
# shared convenience archives when both final targets start together.
make -C "${BUILD_DIR}" -j"${JOBS}" src/litedoged
make -C "${BUILD_DIR}" -j"${JOBS}" src/litedoge-cli
"${ROOT}/build-web.sh" linux

mkdir -p "${DIST}"
cp "${BUILD_DIR}/src/litedoged" "${DIST}/"
cp "${BUILD_DIR}/src/litedoge-cli" "${DIST}/"
cp "${ROOT}/contrib/linux/litedoge.conf.example" "${DIST}/"
cp "${ROOT}/contrib/linux/README.txt" "${DIST}/"

rm -f "${ROOT}/LiteDoge-Linux-x86_64.tar.gz"
tar czf "${ROOT}/LiteDoge-Linux-x86_64.tar.gz" -C "${ROOT}/dist" LiteDoge-Linux-x86_64

echo "Package: ${DIST}"
echo "Archive: ${ROOT}/LiteDoge-Linux-x86_64.tar.gz"
sha256sum "${ROOT}/LiteDoge-Linux-x86_64.tar.gz"
