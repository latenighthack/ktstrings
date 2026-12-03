# Qt consumer fixture: consumes the output of `./gradlew collectKtstringsQt` exactly as ktstrings-qt/README.md documents.
#   cmake -S . -B build -DKTSTRINGS_OUTPUT=<build/outputs/ktstrings/qt> -DKTSTRINGS_DESKTOP_TEXT=<build/desktop-text.json>
cmake_minimum_required(VERSION 3.21)
project(ktstrings_qt_consumer LANGUAGES CXX)

set(KTSTRINGS_OUTPUT "${CMAKE_CURRENT_LIST_DIR}/build/outputs/ktstrings/qt" CACHE PATH "collectKtstringsQt output directory")
set(KTSTRINGS_DESKTOP_TEXT "${CMAKE_CURRENT_LIST_DIR}/build/desktop-text.json" CACHE FILEPATH "Kotlin-resolved DesktopText values (writeDesktopText)")
set(KTSTRINGS_CASES "${CMAKE_CURRENT_LIST_DIR}/../shared/cases.json" CACHE FILEPATH "Shared integration cases")

find_package(Qt6 6.5 REQUIRED COMPONENTS Core Test Qml LinguistTools)
set(CMAKE_AUTOMOC ON)

add_subdirectory(${KTSTRINGS_OUTPUT}/runtime ktstrings-runtime)            # target ktstrings::qt

add_executable(tst_shared_cases tst_shared_cases.cpp)
target_link_libraries(tst_shared_cases PRIVATE ktstrings::qt Qt6::Test Qt6::Qml)
ktstrings_qt_add_catalog(tst_shared_cases URI Ktstrings.Appleproof GENERATED_DIR ${KTSTRINGS_OUTPUT}/generated)

# .ts -> .qm (lrelease -idbased)
ktstrings_qt_add_qm(tst_shared_cases_qm TS_DIR ${KTSTRINGS_OUTPUT} QM_DIR ${CMAKE_BINARY_DIR}/ktstrings)
add_dependencies(tst_shared_cases tst_shared_cases_qm)
target_compile_definitions(tst_shared_cases PRIVATE
    KTSTRINGS_QM_DIR="${CMAKE_BINARY_DIR}/ktstrings"
    KTSTRINGS_CASES="${KTSTRINGS_CASES}"
    KTSTRINGS_DESKTOP_TEXT="${KTSTRINGS_DESKTOP_TEXT}")

enable_testing()
add_test(NAME tst_shared_cases COMMAND tst_shared_cases)
