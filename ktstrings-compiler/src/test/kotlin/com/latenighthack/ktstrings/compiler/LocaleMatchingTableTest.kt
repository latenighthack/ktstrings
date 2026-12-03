package com.latenighthack.ktstrings.compiler

import com.latenighthack.ktstrings.LocaleSelection
import com.latenighthack.ktstrings.compiler.LocaleMatchingTable.computed
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class LocaleMatchingTableTest {
    @Test
    fun kotlinFollowsTheWrittenRule() {
        for (row in LocaleMatchingTable.rules) {
            assertEquals(row, row.computed())
            // The single-locale overload is the one-element list.
            row.preferences.singleOrNull()?.let {
                assertEquals(row.expected, LocaleSelection.select(it, row.available, row.source), row.toString())
            }
        }
    }

    @Test
    fun committedTableIsCurrent() {
        assertEquals(
            LocaleMatchingTable.json(),
            Files.readString(Path.of("../integration/shared/locale-matching.json")),
            "Run ./gradlew :ktstrings-compiler:generateLocaleMatchingTable",
        )
    }
}
