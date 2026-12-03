# Qt Test project for the ktstrings Qt resolver. Fixtures come from
#   ./gradlew :ktstrings-compiler:generateQtTestFixtures
# (see scripts/verify-qt.sh, which does that and then configures and runs this project).
find_package(Qt6 6.5 REQUIRED COMPONENTS Test Qml Concurrent)

set(KTSTRINGS_FIXTURES "${CMAKE_CURRENT_LIST_DIR}/../../ktstrings-compiler/build/qt-fixtures"
    CACHE PATH "Directory written by generateQtTestFixtures")
if(NOT EXISTS "${KTSTRINGS_FIXTURES}/plural-table.json")
    message(FATAL_ERROR "Fixtures not found in ${KTSTRINGS_FIXTURES}; run ./gradlew :ktstrings-compiler:generateQtTestFixtures")
endif()

# .qm files need lrelease (Qt6LinguistTools). Without it the .qm-dependent tests skip themselves.
find_package(Qt6 6.5 QUIET COMPONENTS LinguistTools)
set(qm_dir "")
set(qm_ns_dir "")
if(Qt6LinguistTools_FOUND)
    set(qm_dir "${CMAKE_CURRENT_BINARY_DIR}/qm")
    ktstrings_qt_add_qm(ktstrings_test_qm TS_DIR "${KTSTRINGS_FIXTURES}/shop/qt" QM_DIR "${qm_dir}")
    set(qm_ns_dir "${CMAKE_CURRENT_BINARY_DIR}/qm-ns")
    ktstrings_qt_add_qm(ktstrings_test_qm_ns TS_DIR "${KTSTRINGS_FIXTURES}/shopns/qt" QM_DIR "${qm_ns_dir}")
    add_test(NAME lrelease_clean
        COMMAND ${CMAKE_COMMAND} -DLRELEASE=$<TARGET_FILE:Qt6::lrelease>
                -DTS_DIRS=${KTSTRINGS_FIXTURES}/shop/qt$<SEMICOLON>${KTSTRINGS_FIXTURES}/plural/qt$<SEMICOLON>${KTSTRINGS_FIXTURES}/shopns/qt
                -DOUT_DIR=${CMAKE_CURRENT_BINARY_DIR}/lrelease-check
                -P ${CMAKE_CURRENT_LIST_DIR}/check_lrelease.cmake)
else()
    message(WARNING "ktstrings: lrelease (Qt6LinguistTools) not found; .qm tests will be skipped")
endif()

function(ktstrings_test name)
    add_executable(${name} ${ARGN})
    set_target_properties(${name} PROPERTIES AUTOMOC ON)
    target_link_libraries(${name} PRIVATE ktstrings::qt Qt6::Test)
    target_compile_definitions(${name} PRIVATE
        KTSTRINGS_FIXTURES="${KTSTRINGS_FIXTURES}" KTSTRINGS_QM_DIR="${qm_dir}" KTSTRINGS_QM_NS_DIR="${qm_ns_dir}")
    add_test(NAME ${name} COMMAND ${name})
    if(TARGET ktstrings_test_qm)
        add_dependencies(${name} ktstrings_test_qm ktstrings_test_qm_ns)
    endif()
endfunction()

ktstrings_test(tst_formatter tst_formatter.cpp)
ktstrings_test(tst_selection tst_selection.cpp)
ktstrings_test(tst_plural tst_plural.cpp "${KTSTRINGS_FIXTURES}/plural/qt/generated/PluralfixCatalog.cpp")
target_include_directories(tst_plural PRIVATE "${KTSTRINGS_FIXTURES}/plural/qt/generated")

# Resolver + generated catalog + QML singleton, compiled as one QML module in the test executable.
ktstrings_test(tst_catalog tst_catalog.cpp)
ktstrings_qt_add_catalog(tst_catalog URI Ktstrings.Shop GENERATED_DIR "${KTSTRINGS_FIXTURES}/shop/qt/generated")
target_link_libraries(tst_catalog PRIVATE Qt6::Qml Qt6::Concurrent)
