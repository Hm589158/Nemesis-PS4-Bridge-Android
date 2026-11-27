#!/usr/bin/env bash
# Builds Apollo's patcher (GPL-3.0, used only as a test oracle, never shipped) and prints the checksum it
# writes for each file. Usage: run_oracle.sh <file>...
set -euo pipefail
WORK="${WORK:-$(mktemp -d)}"
if [ ! -x "$WORK/apollo-lib/tools/patcher" ]; then
  git clone --depth 1 https://github.com/bucanero/apollo-lib "$WORK/apollo-lib"
  git clone --depth 1 https://github.com/bucanero/apollo-patches "$WORK/apollo-patches"
  # needs libmbedtls-dev and zlib1g-dev
  make -C "$WORK/apollo-lib/tools" patcher \
    CFLAGS="-O2 -I../include -I. -D_GNU_SOURCE -D_USE_MBEDTLS -DAPOLLO_CLI -DAPOLLO_NO_PYTHON" \
    LDFLAGS="-lz -lm -lmbedcrypto"
fi
for f in "$@"; do
  tmp="$WORK/$(basename "$f").patched"
  cp "$f" "$tmp"
  "$WORK/apollo-lib/tools/patcher" "$WORK/apollo-patches/PS4/CUSA04402.savepatch" 1 "$tmp" >/dev/null
  printf '%s=0x%08X\n' "$(basename "$f")" "0x$(od -A n -t x4 -j 8 -N 4 "$tmp" | tr -d ' ')"
done
