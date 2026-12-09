#!/usr/bin/env bash
#
# Build the simple LiteDoge Windows wallet GUI.
#
# Cross-build from Linux with the MinGW-w64 prefix in .windeps, or run it in
# an MSYS2 MinGW64 shell. The result goes into dist/LiteDoge-Windows-x64.
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WALLET_DIR="${ROOT}/contrib/windows/wallet"
BUILD_DIR="${BUILD_DIR:-${ROOT}/build-win}"
DIST="${ROOT}/dist/LiteDoge-Windows-x64"

if [[ -x "${ROOT}/.windeps/usr/usr/bin/x86_64-w64-mingw32-g++-posix" ]]; then
    CXX="${CXX:-${ROOT}/.windeps/usr/usr/bin/x86_64-w64-mingw32-g++-posix}"
    WINDRES="${WINDRES:-${ROOT}/.windeps/usr/usr/bin/x86_64-w64-mingw32-windres}"
else
    CXX="${CXX:-x86_64-w64-mingw32-g++}"
    WINDRES="${WINDRES:-x86_64-w64-mingw32-windres}"
fi

if ! command -v "${CXX}" >/dev/null 2>&1; then
    echo "error: MinGW C++ compiler not found: ${CXX}" >&2
    exit 1
fi
if ! command -v "${WINDRES}" >/dev/null 2>&1; then
    echo "error: MinGW resource compiler not found: ${WINDRES}" >&2
    exit 1
fi

mkdir -p "${BUILD_DIR}" "${DIST}"

RESOURCE="${BUILD_DIR}/litedoge-wallet-resource.o"
"${WINDRES}" -I"${ROOT}" -I"${WALLET_DIR}" \
    -i "${WALLET_DIR}/litedoge-wallet.rc" -o "${RESOURCE}"

CFLAGS=(
    -std=c++17 -O2 -Wall -Wextra
    -municode -mwindows
    -static-libgcc -static-libstdc++
    -Wl,--nxcompat -Wl,--dynamicbase
)

LIBS=(
    -lwinhttp -lcomctl32 -lgdi32 -luser32 -lshell32 -lbcrypt
)

"${CXX}" "${CFLAGS[@]}" \
    -o "${DIST}/litedoge-wallet.exe" \
    "${WALLET_DIR}/litedoge-wallet.cpp" "${RESOURCE}" \
    "${LIBS[@]}"

echo "Built: ${DIST}/litedoge-wallet.exe"
