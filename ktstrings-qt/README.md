# ktstrings Qt runtime

C++ sources that resolve ktstrings messages in Qt apps. They are shipped as source (Qt's C++ ABI depends on the
compiler and Qt build): `ktstrings --platforms qt` writes a copy of `CMakeLists.txt` and `src/` to
`<output>/qt/runtime/`, next to the `.ts` files and the generated C++ in `<output>/qt/generated/`.

```cmake
add_subdirectory(${KTSTRINGS_OUTPUT}/qt/runtime ktstrings-runtime)            # target ktstrings::qt
add_executable(app main.cpp)
target_link_libraries(app PRIVATE ktstrings::qt)
ktstrings_qt_add_catalog(app URI Ktstrings.Shop GENERATED_DIR ${KTSTRINGS_OUTPUT}/qt/generated)

# .ts -> .qm (the .ts files are compiled with -idbased; ktstrings never runs lrelease itself)
find_package(Qt6 REQUIRED COMPONENTS LinguistTools)
ktstrings_qt_add_qm(app_qm TS_DIR ${KTSTRINGS_OUTPUT}/qt QM_DIR ${CMAKE_BINARY_DIR}/ktstrings)
```

```cpp
ktstrings::QtResolver resolver(qmDirectory);                 // loads <qmDirectory>/<namespace>_<locale>.qm lazily
ktstrings::shop::ShopStrings::setResolver(&resolver);        // before the QML engine creates the singleton
```

```qml
import Ktstrings.Shop
Text { text: { ShopStrings.preferences; return ShopStrings.welcome(name, shop) } }
```

The resolver looks keys up as `translate(context, id)`: `.qm` files must be built with `lrelease -idbased`
from the generated `.ts` files. Whether the `.ts` context takes part in the lookup depends on the `lrelease` version
(Qt 6.12 keeps it, Qt 6.8 drops it), so the resolver tries the context `ktstrings` (default), then the catalog
namespace (the key prefix before the first `.`), then the empty context. Both context naming modes work without
configuration.

Locale preferences are matched by `ktstrings::LocaleSelection`, the same rule as Kotlin
([Locale matching](../docs/catalogs.md#locale-matching)).

Integer arguments are printed as plain ASCII digits with no grouping (`-` for negatives) in every locale, as on
every ktstrings platform.

Tests: `scripts/verify-qt.py` (needs Qt 6 with Qml, Test, Concurrent and LinguistTools).
