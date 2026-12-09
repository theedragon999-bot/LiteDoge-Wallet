#!/usr/bin/env bash
#
# Build the LiteDoge local web wallet.
#
# Usage:
#   ./build-web.sh linux
#   ./build-web.sh windows
#
# The Windows build uses the local MinGW-w64 toolchain. The Linux build uses
# the system g++.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TARGET="${1:-linux}"
SOURCE="${ROOT}/contrib/web-wallet/litedoge-web.cpp"
PAGE="${ROOT}/contrib/web-wallet/index.html"

if [[ ! -f "${SOURCE}" || ! -f "${PAGE}" ]]; then
    echo "error: web wallet sources are missing" >&2
    exit 1
fi

if [[ "${TARGET}" == "windows" ]]; then
    if [[ -x "${ROOT}/.windeps/usr/usr/bin/x86_64-w64-mingw32-g++-posix" ]]; then
        CXX="${CXX:-${ROOT}/.windeps/usr/usr/bin/x86_64-w64-mingw32-g++-posix}"
    else
        CXX="${CXX:-x86_64-w64-mingw32-g++}"
    fi
    OUT="${ROOT}/dist/LiteDoge-Windows-x64"
    EXT=".exe"
    FLAGS=(-std=c++17 -O2 -Wall -Wextra
           -static-libgcc -static-libstdc++
           -Wl,--nxcompat -Wl,--dynamicbase)
    LIBS=(-lws2_32 -lbcrypt)
elif [[ "${TARGET}" == "linux" ]]; then
    CXX="${CXX:-g++}"
    OUT="${ROOT}/dist/LiteDoge-Linux-x86_64"
    EXT=""
    FLAGS=(-std=c++17 -O2 -Wall -Wextra -pthread
           -Wl,-z,relro -Wl,-z,now)
    LIBS=()
else
    echo "Usage: $0 [linux|windows]" >&2
    exit 2
fi

if ! command -v "${CXX}" >/dev/null 2>&1; then
    echo "error: C++ compiler not found: ${CXX}" >&2
    exit 1
fi

mkdir -p "${OUT}/web/assets" "${OUT}/web/api"
"${CXX}" "${FLAGS[@]}" -o "${OUT}/litedoge-web${EXT}" "${SOURCE}" "${LIBS[@]}"
cp "${PAGE}" "${OUT}/web/index.html"
cp "${ROOT}/contrib/web-wallet/assets/shibe-hero.jpg" "${OUT}/web/assets/shibe-hero.jpg"
cp "${ROOT}/contrib/web-wallet/api/openapi.json" "${OUT}/web/api/openapi.json"

echo "Built: ${OUT}/litedoge-web${EXT}"
