cmake_minimum_required(VERSION 3.22)
project(bloxa_native VERSION 2.0.0 LANGUAGES CXX)

# BLOXA Android core logic in portable C++17.
#   * Built by the Android Gradle plugin (externalNativeBuild) for every ABI -> libbloxa.so (+ JNI bridge).
#   * Built on desktop (MSVC/Clang/GCC) for fast unit tests against the shared contract fixtures.

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

get_filename_component(BLOXA_REPO_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../.." ABSOLUTE)
set(BLOXA_CONTRACTS_DIR "${BLOXA_REPO_ROOT}/shared/contracts")

# ---- Embed shared contracts (single source of truth) into a generated header -------------------
function(bloxa_embed_json VAR FILE OUT_VAR)
  file(READ "${FILE}" content)
  string(LENGTH "${content}" len)
  set(pieces "")
  set(pos 0)
  while(pos LESS len)
    string(SUBSTRING "${content}" ${pos} 3000 chunk)
    string(APPEND pieces "    R\"BLOXA(${chunk})BLOXA\"\n")
    math(EXPR pos "${pos} + 3000")
  endwhile()
  set(${OUT_VAR} "inline constexpr const char* ${VAR} =\n${pieces};\n" PARENT_SCOPE)
  set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${FILE}")
endfunction()

bloxa_embed_json(kErrorCodesJson "${BLOXA_CONTRACTS_DIR}/common/error-codes.json" EMBED_ERRORS)
bloxa_embed_json(kAvatarSpecJson "${BLOXA_CONTRACTS_DIR}/avatars/avatar-render-spec.json" EMBED_AVATAR)
set(BLOXA_GENERATED_DIR "${CMAKE_CURRENT_BINARY_DIR}/generated")
file(WRITE "${BLOXA_GENERATED_DIR}/bloxa/contracts_embedded.hpp.tmp"
  "// GENERATED from shared/contracts by CMake. Do not edit.\n#pragma once\nnamespace bloxa::contracts {\n${EMBED_ERRORS}\n${EMBED_AVATAR}\n}\n")
file(COPY_FILE "${BLOXA_GENERATED_DIR}/bloxa/contracts_embedded.hpp.tmp"
     "${BLOXA_GENERATED_DIR}/bloxa/contracts_embedded.hpp" ONLY_IF_DIFFERENT)

# ---- Core library -------------------------------------------------------------------------------
add_library(bloxa_core STATIC
  core/error_handling/error_mapper.cpp
  core/networking/endpoints.cpp
  core/networking/supabase_client.cpp
  core/authentication/auth_service.cpp
  core/storage/cache_store.cpp
  core/services/services.cpp
  core/util/encoding.cpp
  features/avatar/avatar_renderer.cpp
  features/app/app_facade.cpp
)
target_include_directories(bloxa_core PUBLIC
  "${CMAKE_CURRENT_SOURCE_DIR}"
  "${CMAKE_CURRENT_SOURCE_DIR}/third_party"
  "${BLOXA_GENERATED_DIR}")
if(MSVC)
  target_compile_options(bloxa_core PRIVATE /W4 /permissive- /utf-8 /EHsc /bigobj)
else()
  target_compile_options(bloxa_core PRIVATE -Wall -Wextra -Wpedantic)
endif()

# ---- Android shared library with the JNI bridge -------------------------------------------------
if(ANDROID)
  add_library(bloxa SHARED ../jni/bloxa_jni.cpp)
  target_link_libraries(bloxa PRIVATE bloxa_core log android)
endif()

# ---- Desktop unit tests -------------------------------------------------------------------------
option(BLOXA_BUILD_TESTS "Build native unit tests" ON)
if(BLOXA_BUILD_TESTS AND NOT ANDROID)
  enable_testing()
  add_executable(bloxa_native_tests ../tests/native_tests.cpp)
  target_link_libraries(bloxa_native_tests PRIVATE bloxa_core)
  target_compile_definitions(bloxa_native_tests PRIVATE BLOXA_CONTRACTS_DIR="${BLOXA_CONTRACTS_DIR}")
  if(MSVC)
    target_compile_options(bloxa_native_tests PRIVATE /W4 /utf-8 /EHsc /bigobj)
  endif()
  add_test(NAME bloxa_native_tests COMMAND bloxa_native_tests)
endif()
