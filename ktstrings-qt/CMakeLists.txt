# ktstrings Qt runtime: the C++ resolver (QtResolver) and the LocaleSelection port.
#
# This file is shipped as source next to the generated Qt output (`<output>/qt/runtime/`) because Qt's
# C++ ABI depends on the compiler and the Qt build. Consume it with add_subdirectory():
#
#   add_subdirectory(path/to/qt/runtime ktstrings-runtime)
#   add_executable(app main.cpp)
#   target_link_libraries(app PRIVATE ktstrings::qt)
#
#   # Optional: the typed catalog accessors (C++ plural rules, locale selection and the QML singleton).
#   ktstrings_qt_add_catalog(app URI Ktstrings.Shop GENERATED_DIR path/to/qt/generated)
#
# `.ts` files are compiled with `lrelease -idbased <file>.ts -qm <file>.qm` (see ktstrings_qt_add_qm below).
cmake_minimum_required(VERSION 3.21)

if(NOT DEFINED PROJECT_NAME)
    project(ktstrings_qt LANGUAGES CXX)
endif()

find_package(Qt6 6.5 REQUIRED COMPONENTS Core)

add_library(ktstrings_qt STATIC
    src/ktstrings/LocaleSelection.cpp
    src/ktstrings/LocaleSelection.h
    src/ktstrings/QtResolver.cpp
    src/ktstrings/QtResolver.h
)
add_library(ktstrings::qt ALIAS ktstrings_qt)
target_include_directories(ktstrings_qt PUBLIC "${CMAKE_CURRENT_LIST_DIR}/src")
target_link_libraries(ktstrings_qt PUBLIC Qt6::Core)
target_compile_features(ktstrings_qt PUBLIC cxx_std_17)
set_target_properties(ktstrings_qt PROPERTIES POSITION_INDEPENDENT_CODE ON)

# ktstrings_qt_add_catalog(<target> URI <qml-uri> GENERATED_DIR <dir> [VERSION <major.minor>])
#
# Adds the generated `*Catalog.*` and `*Strings.*` sources from GENERATED_DIR to an existing <target>
# as a QML module (the QML singleton `<Namespace>Strings` is registered in URI) and links ktstrings::qt.
function(ktstrings_qt_add_catalog target)
    cmake_parse_arguments(ARG "" "URI;GENERATED_DIR;VERSION" "" ${ARGN})
    if(NOT ARG_URI OR NOT ARG_GENERATED_DIR)
        message(FATAL_ERROR "ktstrings_qt_add_catalog: URI and GENERATED_DIR are required")
    endif()
    if(NOT ARG_VERSION)
        set(ARG_VERSION 1.0)
    endif()
    find_package(Qt6 6.5 REQUIRED COMPONENTS Qml)
    file(GLOB generated_sources CONFIGURE_DEPENDS "${ARG_GENERATED_DIR}/*.cpp" "${ARG_GENERATED_DIR}/*.h")
    set_target_properties(${target} PROPERTIES AUTOMOC ON)
    if(COMMAND qt_policy)
        qt_policy(SET QTP0001 NEW)  # ':/qt/qml/' is the default resource prefix
    endif()
    qt_add_qml_module(${target} URI ${ARG_URI} VERSION ${ARG_VERSION} SOURCES ${generated_sources})
    target_include_directories(${target} PRIVATE "${ARG_GENERATED_DIR}")
    target_link_libraries(${target} PRIVATE ktstrings::qt Qt6::Qml)
endfunction()

# ktstrings_qt_add_qm(<target> TS_DIR <dir> QM_DIR <dir>)
#
# Custom target <target> that runs `lrelease -idbased` over every `*.ts` in TS_DIR into QM_DIR.
# Requires the Qt6::lrelease tool (Qt6LinguistTools).
function(ktstrings_qt_add_qm target)
    cmake_parse_arguments(ARG "" "TS_DIR;QM_DIR" "" ${ARGN})
    find_package(Qt6 6.5 REQUIRED COMPONENTS LinguistTools)
    file(GLOB ts_files CONFIGURE_DEPENDS "${ARG_TS_DIR}/*.ts")
    set(qm_files)
    foreach(ts IN LISTS ts_files)
        get_filename_component(name "${ts}" NAME_WE)
        set(qm "${ARG_QM_DIR}/${name}.qm")
        add_custom_command(OUTPUT "${qm}"
            COMMAND ${CMAKE_COMMAND} -E make_directory "${ARG_QM_DIR}"
            COMMAND Qt6::lrelease -idbased "${ts}" -qm "${qm}"
            DEPENDS "${ts}"
            VERBATIM)
        list(APPEND qm_files "${qm}")
    endforeach()
    add_custom_target(${target} ALL DEPENDS ${qm_files})
endfunction()

if(PROJECT_NAME STREQUAL "ktstrings_qt" AND EXISTS "${CMAKE_CURRENT_LIST_DIR}/tests/CMakeLists.txt")
    option(KTSTRINGS_QT_BUILD_TESTS "Build the ktstrings Qt tests" ON)
    if(KTSTRINGS_QT_BUILD_TESTS)
        enable_testing()
        add_subdirectory(tests)
    endif()
endif()
