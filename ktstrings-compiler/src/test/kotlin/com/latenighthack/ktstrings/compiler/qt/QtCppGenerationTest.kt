package com.latenighthack.ktstrings.compiler.qt

import com.latenighthack.ktstrings.compiler.GenerationOptions
import com.latenighthack.ktstrings.compiler.plural.CppPluralRenderer
import com.latenighthack.ktstrings.compiler.plural.PluralRuleParser
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QtCppGenerationTest {
    @TempDir lateinit var directory: Path

    @Test
    fun writesCppRuntimeAndFixturesForTheQtProject() {
        QtFixtures.generate(directory)
        val shop = directory.resolve("shop/qt")
        for (file in listOf("ShopCatalog.h", "ShopCatalog.cpp", "ShopStrings.h", "ShopStrings.cpp")) {
            assertTrue(Files.exists(shop.resolve("generated/$file")), file)
        }
        for (file in listOf(
            "CMakeLists.txt",
            "src/ktstrings/QtResolver.h",
            "src/ktstrings/QtResolver.cpp",
            "src/ktstrings/LocaleSelection.cpp",
        )) {
            assertTrue(Files.exists(shop.resolve("runtime/$file")), file)
        }
        assertTrue(Files.exists(directory.resolve("plural-table.json")))
        val rules = Files.readString(directory.resolve("plural/qt/generated/PluralfixCatalog.cpp"))
        for (locale in QtFixtures.PLURAL_LOCALES) assertContains(rules, "QLatin1String(\"$locale\")")
        assertFalse("double" in rules || "float" in rules)
    }

    @Test
    fun generatedStringsTypeEveryMessage() {
        QtFixtures.generate(directory)
        val header = Files.readString(directory.resolve("shop/qt/generated/ShopStrings.h"))
        assertContains(header, "Q_INVOKABLE QString welcome(const QString& name, const QString& shop) const;")
        assertContains(header, "Q_INVOKABLE QString cartItems(int count) const;")
        assertContains(header, "Q_INVOKABLE QString onlyEnglish() const;")
        assertContains(header, "Q_INVOKABLE QString class_(const QString& new_) const;")
        val source = Files.readString(directory.resolve("shop/qt/generated/ShopStrings.cpp"))
        assertContains(source, "QStringLiteral(\"shop.cart.items_\") + pluralCategory(ktLocale, count)")
        assertContains(source, "QVariantList{name, shop}")
    }

    @Test
    fun cppRendererUsesOnlyIntegerArithmetic() {
        for (locale in QtFixtures.PLURAL_LOCALES) {
            val text = CppPluralRenderer.renderFunction("f", PluralRuleParser.forLocale(locale))
            assertContains(text, "const char* f(")
            assertFalse(Regex("\\d\\.\\d").containsMatchIn(text), locale)
        }
        assertEquals(
            "const char* f([[maybe_unused]] int n) {\n    return \"other\";\n}\n",
            CppPluralRenderer.renderFunction("f", PluralRuleParser.forLocale("ja")),
        )
    }

    @Test
    fun runtimeIsPackagedWithEveryCompilerOutput() {
        val out = directory.resolve("o")
        QtEmitter().emit(QtFixtures.shop, GenerationOptions(), out)
        assertTrue(Files.exists(out.resolve("qt/runtime/src/ktstrings/QtResolver.h")))
    }
}
