#!/usr/bin/env bash
#
# Build the LiteDoge node for Windows x64 with the depends system, then
# package it with the simple native wallet.
#
# The depends tree and the MinGW-w64 compiler must be present first. See
# contrib/windows/README.txt. This script is for a Linux cross-build.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
HOST="x86_64-w64-mingw32"
PREFIX="${ROOT}/depends/${HOST}"
BUILD_DIR="${BUILD_DIR:-${ROOT}/build-win-node}"
DIST="${ROOT}/dist/LiteDoge-Windows-x64"
JOBS="${JOBS:-$(getconf _NPROCESSORS_ONLN 2>/dev/null || echo 2)}"

export PATH="${ROOT}/.tools/cross/bin:${ROOT}/.tools/bin:${ROOT}/.deps/usr/usr/bin:${ROOT}/.deps/usr/bin:${PATH}"
export LD_LIBRARY_PATH="${ROOT}/.deps/usr/usr/lib/x86_64-linux-gnu:${ROOT}/.deps/usr/usr/lib:${LD_LIBRARY_PATH:-}"

if [[ ! -f "${PREFIX}/share/config.site" ]]; then
    echo "error: depends tree not found: ${PREFIX}" >&2
    echo "Run: make -C depends HOST=${HOST} NO_QT=1 NO_ZMQ=1 NO_UPNP=1 NO_NATPMP=1" >&2
    exit 1
fi
if ! command -v "${HOST}-g++" >/dev/null 2>&1; then
    echo "error: ${HOST}-g++ not found in PATH" >&2
    exit 1
fi

mkdir -p "${BUILD_DIR}"
if [[ ! -f "${BUILD_DIR}/Makefile" ]]; then
    (
        cd "${BUILD_DIR}"
        CONFIG_SITE="${PREFIX}/share/config.site" \
        "${ROOT}/configure" --host="${HOST}" --prefix=/ \
            --disable-bench --disable-tests --without-gui --disable-zmq \
            --without-miniupnpc --without-natpmp --disable-fuzz-binary \
            --with-sqlite=yes
    )
fi

# Build the two programs one at a time. The upstream Makefile can race on
# shared convenience archives when both final targets start together.
make -C "${BUILD_DIR}" -j"${JOBS}" src/litedoged.exe
make -C "${BUILD_DIR}" -j"${JOBS}" src/litedoge-cli.exe

rm -rf "${DIST}"
mkdir -p "${DIST}"
cp "${BUILD_DIR}/src/litedoged.exe" "${DIST}/"
cp "${BUILD_DIR}/src/litedoge-cli.exe" "${DIST}/"
cp "${ROOT}/contrib/windows/litedoge.conf.example" "${DIST}/"
cp "${ROOT}/contrib/windows/README.txt" "${DIST}/"

OBJDUMP="${HOST}-objdump"
DLL_DIRS=(
    "${PREFIX}/bin"
    "${ROOT}/.windeps/usr/usr/lib/gcc/x86_64-w64-mingw32/13-posix"
    "${ROOT}/.windeps/usr/usr/x86_64-w64-mingw32/lib"
    "${ROOT}/.windeps/usr/usr/bin"
)

copy_dll() {
    local dll="$1"
    local dir
    for dir in "${DLL_DIRS[@]}"; do
        if [[ -f "${dir}/${dll}" ]]; then
            cp "${dir}/${dll}" "${DIST}/"
            return 0
        fi
    done
    local found
    found="$(find "${ROOT}/.windeps" "${PREFIX}" -name "${dll}" -print -quit 2>/dev/null || true)"
    if [[ -n "${found}" ]]; then
        cp "${found}" "${DIST}/"
        return 0
    fi
    return 1
}

SYSTEM_DLLS=" ADVAPI32.dll KERNEL32.dll MSWSOCK.dll SHELL32.dll SHLWAPI.dll WS2_32.dll WSOCK32.dll msvcrt.dll bcrypt.dll ntdll.dll RPCRT4.dll SECUR32.dll IPHLPAPI.dll DNSAPI.dll USER32.dll GDI32.dll OLE32.dll OLEAUT32.dll COMDLG32.dll COMCTL32.dll WINHTTP.dll CRYPT32.dll WINMM.dll "
check_imports() {
    local file="$1"
    local dll
    for dll in $("${OBJDUMP}" -p "${file}" | awk '/DLL Name:/{print $3}'); do
        local dll_upper
        dll_upper="$(printf '%s' "${dll}" | tr '[:lower:]' '[:upper:]')"
        case " ${SYSTEM_DLLS^^} " in *" ${dll_upper} "*) continue ;; esac
        case "${dll}" in api-ms-win-*) continue ;; esac
        if [[ ! -f "${DIST}/${dll}" ]]; then
            if ! copy_dll "${dll}"; then
                echo "error: required DLL not found: ${dll} (needed by $(basename "${file}"))" >&2
                exit 1
            fi
            return 1
        fi
    done
    return 0
}

"${ROOT}/build-wallet-win.sh"
"${ROOT}/build-web.sh" windows

changed=1
while [[ "${changed}" -eq 1 ]]; do
    changed=0
    check_imports "${DIST}/litedoged.exe" || changed=1
    check_imports "${DIST}/litedoge-cli.exe" || changed=1
    check_imports "${DIST}/litedoge-wallet.exe" || changed=1
    check_imports "${DIST}/litedoge-web.exe" || changed=1
    for file in "${DIST}"/*.dll; do
        [[ -e "${file}" ]] || continue
        check_imports "${file}" || changed=1
    done
done

rm -f "${ROOT}/LiteDoge-Windows-x64.zip"
(
    cd "${ROOT}/dist"
    cmake -E tar cf "${ROOT}/LiteDoge-Windows-x64.zip" --format=zip LiteDoge-Windows-x64
)

echo "Package: ${DIST}"
echo "Zip:     ${ROOT}/LiteDoge-Windows-x64.zip"
