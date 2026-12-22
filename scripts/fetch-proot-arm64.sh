#!/usr/bin/env bash
set -euo pipefail

# Fetches official Termux arm64 (aarch64) proot + libtalloc + libandroid-shmem packages,
# verifies every .deb against the official Termux APT Packages index SHA-256,
# and installs them into app/src/main/jniLibs/arm64-v8a/ for Android 10+ W^X compliance.

REPO_BASE="https://packages.termux.dev/apt/termux-main"
PACKAGES_INDEX_URL="${REPO_BASE}/dists/stable/main/binary-aarch64/Packages"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
OUT_DIR="${PROJECT_ROOT}/app/src/main/jniLibs/arm64-v8a"
TMP_DIR="$(mktemp -d)"

cleanup() {
    rm -rf "${TMP_DIR}"
}
trap cleanup EXIT

mkdir -p "${OUT_DIR}"

echo "[GMH] Downloading official Termux aarch64 Packages index..."
if curl -fsSL -A "Mozilla/5.0 (compatible; Google-Agent; +https://developers.google.com/crawling/docs/crawlers-fetchers/google-agent)" --retry 3 --retry-delay 2 "${PACKAGES_INDEX_URL}.gz" -o "${TMP_DIR}/Packages.gz"; then
    gzip -dc "${TMP_DIR}/Packages.gz" > "${TMP_DIR}/Packages"
else
    curl -fsSL -A "Mozilla/5.0 (compatible; Google-Agent; +https://developers.google.com/crawling/docs/crawlers-fetchers/google-agent)" --retry 3 --retry-delay 2 "${PACKAGES_INDEX_URL}" -o "${TMP_DIR}/Packages"
fi

fetch_and_extract_deb() {
    local pkg_name="$1"
    local extract_dir="${TMP_DIR}/extract_${pkg_name}"
    mkdir -p "${extract_dir}"

    local meta
    meta="$(awk -v pkg="${pkg_name}" '
        BEGIN { RS=""; FS="\n" }
        {
            p=""; f=""; s="";
            for (i=1; i<=NF; i++) {
                if ($i ~ /^Package: /) { p=substr($i, 10) }
                else if ($i ~ /^Filename: /) { f=substr($i, 11) }
                else if ($i ~ /^SHA256: /) { s=substr($i, 9) }
            }
            if (p == pkg) {
                print f "|" s
                exit
            }
        }
    ' "${TMP_DIR}/Packages")"

    if [[ -z "${meta}" ]]; then
        echo "[GMH] ERROR: Package '${pkg_name}' not found in Termux aarch64 index." >&2
        exit 1
    fi

    local rel_path="${meta%%|*}"
    local expected_sha="${meta##*|}"
    local deb_url="${REPO_BASE}/${rel_path}"
    local deb_file="${TMP_DIR}/${pkg_name}.deb"

    echo "[GMH] Downloading ${pkg_name}: ${deb_url}"
    curl -fsSL -A "Mozilla/5.0 (compatible; Google-Agent; +https://developers.google.com/crawling/docs/crawlers-fetchers/google-agent)" --retry 3 --retry-delay 2 "${deb_url}" -o "${deb_file}"

    local actual_sha
    actual_sha="$(sha256sum "${deb_file}" | awk '{print $1}')"
    if [[ "${actual_sha}" != "${expected_sha}" ]]; then
        echo "[GMH] ERROR: SHA-256 mismatch for ${pkg_name}!" >&2
        exit 1
    fi
    echo "[GMH] Verified SHA-256 for ${pkg_name}: ${actual_sha}"

    dpkg-deb -x "${deb_file}" "${extract_dir}"
}

fetch_and_extract_deb "proot"
fetch_and_extract_deb "libtalloc"
fetch_and_extract_deb "libandroid-shmem"

TERMUX_PREFIX="data/data/com.termux/files/usr"
PROOT_BIN="${TMP_DIR}/extract_proot/${TERMUX_PREFIX}/bin/proot"
LOADER_BIN="${TMP_DIR}/extract_proot/${TERMUX_PREFIX}/libexec/proot/loader"
TALLOC_SO="$(find "${TMP_DIR}/extract_libtalloc/${TERMUX_PREFIX}/lib" -maxdepth 1 -type f -name 'libtalloc.so.*' | head -n 1)"
SHMEM_SO="${TMP_DIR}/extract_libandroid-shmem/${TERMUX_PREFIX}/lib/libandroid-shmem.so"

for f in "${PROOT_BIN}" "${LOADER_BIN}" "${TALLOC_SO}" "${SHMEM_SO}"; do
    if [[ ! -f "${f}" ]]; then
        echo "[GMH] ERROR: Expected binary missing after extraction: ${f}" >&2
        exit 1
    fi
done

cp -f "${PROOT_BIN}"  "${OUT_DIR}/libproot.so"
cp -f "${LOADER_BIN}" "${OUT_DIR}/libproot_loader.so"
cp -f "${TALLOC_SO}"  "${OUT_DIR}/libtalloc.so"
cp -f "${SHMEM_SO}"   "${OUT_DIR}/libandroid-shmem.so"
chmod 755 "${OUT_DIR}"/*.so

echo "[GMH] Successfully staged arm64-v8a native binaries:"
ls -lh "${OUT_DIR}"/*.so
