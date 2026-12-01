#!/usr/bin/env sh
# Builds and runs the C++ core unit tests (android/tests/native_tests.cpp) with any host g++/clang++ — no CMake
# needed. Works on Linux, macOS and WSL (e.g. `wsl sh scripts/run-native-tests.sh` from Windows).
# Equivalent to: cmake -S android/native -B build/native && cmake --build build/native && ctest --test-dir build/native
set -eu
ROOT=$(cd "$(dirname "$0")/.." && pwd)
CXX=${CXX:-g++}
OUT=${BLOXA_NATIVE_OUT:-/tmp/bloxa-native-tests}
GEN="$OUT/generated/bloxa"
mkdir -p "$GEN"

# Same embedded header the CMake build generates (shared contracts compiled into the core).
{
  echo "// GENERATED from shared/contracts. Do not edit."
  echo "#pragma once"
  echo "namespace bloxa::contracts {"
  printf 'inline constexpr const char* kErrorCodesJson = R"BLOXA('
  cat "$ROOT/shared/contracts/common/error-codes.json"
  echo ')BLOXA";'
  printf 'inline constexpr const char* kAvatarSpecJson = R"BLOXA('
  cat "$ROOT/shared/contracts/avatars/avatar-render-spec.json"
  echo ')BLOXA";'
  echo "}"
} > "$GEN/contracts_embedded.hpp"

N="$ROOT/android/native"
"$CXX" -std=c++17 -O1 -Wall -Wextra -Wpedantic \
  -I"$N" -I"$N/third_party" -I"$OUT/generated" \
  -DBLOXA_CONTRACTS_DIR="\"$ROOT/shared/contracts\"" \
  "$N/core/error_handling/error_mapper.cpp" "$N/core/networking/endpoints.cpp" "$N/core/networking/supabase_client.cpp" \
  "$N/core/authentication/auth_service.cpp" "$N/core/storage/cache_store.cpp" "$N/core/services/services.cpp" \
  "$N/core/util/encoding.cpp" "$N/features/avatar/avatar_renderer.cpp" "$N/features/app/app_facade.cpp" \
  "$ROOT/android/tests/native_tests.cpp" -o "$OUT/bloxa_native_tests"
"$OUT/bloxa_native_tests"
