using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.Json;
using Xunit;

namespace Latenighthack.Ktstrings.Tests;

/// <summary>The same cases as ktstrings/src/commonTest/.../DesktopTextTest.kt and RuntimeTest.kt.</summary>
public class LocaleSelectionTests
{
    private static readonly string[] Available = { "en", "fr", "pt-BR", "zh-Hant-TW", "de" };

    private static string Select(string[] preferences, IReadOnlyList<string>? locales = null) =>
        LocaleSelection.Select(preferences, locales ?? Available, "en");

    [Fact]
    public void FirstMatchingPreferenceWins()
    {
        Assert.Equal("fr", Select(new[] { "fr", "de" }));
        Assert.Equal("de", Select(new[] { "de", "fr" }));
        Assert.Equal("de", Select(new[] { "ja", "es-MX", "de-AT", "fr" }));
    }

    [Fact]
    public void TruncationAppliesPerPreference()
    {
        Assert.Equal("fr", Select(new[] { "fr-CA" }));
        Assert.Equal("pt-BR", Select(new[] { "pt-BR" }));
        Assert.Equal("zh-Hant-TW", Select(new[] { "zh-Hant-TW-x" }));
        Assert.Equal("de", Select(new[] { "it-IT", "de-CH-1996" }));
        Assert.Equal("fr", Select(new[] { "pt", "fr-CA" }));
    }

    [Fact]
    public void ExtensionTagsAndCaseAndUnderscores()
    {
        Assert.Equal("fr", Select(new[] { "fr-CA-u-nu-latn" }));
        Assert.Equal("de", Select(new[] { "DE-at" }));
        Assert.Equal("pt-BR", Select(new[] { "PT_br" }));
        Assert.Equal("fr", Select(new[] { "x-private", "fr" }));
    }

    [Fact]
    public void NoMatchFallsBackToSource()
    {
        Assert.Equal("en", Select(new[] { "ja", "ko" }));
        Assert.Equal("sv", LocaleSelection.Select(new[] { "ja" }, Available, "sv"));
        Assert.Equal("en", Select(new string[0]));
        Assert.Equal("en", Select(new[] { "" }));
        Assert.Equal("en", Select(new[] { "fr" }, new string[0]));
    }

    [Fact]
    public void SinglePreferenceEqualsSingleLocaleSelection()
    {
        var requests = new[]
        {
            "", "en", "EN", "en-GB", "fr", "fr-CA", "fr_CA", "pt", "pt-BR", "pt-br-x-foo", "zh", "zh-Hant", "zh-Hant-TW", "zh-TW",
            "zh-Hans-CN", "de-u-co-phonebk", "de-DE-u-co-phonebk", "x-foo", "ja-JP", "-", "fr-", " fr ", "und", "en-US-POSIX",
        };
        var sets = new List<string[]>
        {
            Available, new string[0], new[] { "en" }, new[] { "fr-CA", "zh-Hant" }, new[] { "PT-br", "DE" },
        };
        foreach (var locales in sets)
        {
            foreach (var request in requests)
            {
                Assert.Equal(
                    LocaleSelection.Select(request, locales, "en"),
                    LocaleSelection.Select(new[] { request }, locales, "en"));
            }
        }
    }

    [Fact]
    public void SelectsCompleteMessageAndProgressiveFallback()
    {
        Assert.Equal("fr", LocaleSelection.Select("fr-CA", new[] { "en", "fr" }, "en"));
        Assert.Equal("en", LocaleSelection.Select("ar-EG", new[] { "en" }, "en"));
        Assert.Equal("zh-Hant", LocaleSelection.Select("zh-Hant-TW-u-nu-latn", new[] { "en", "zh-Hant" }, "en"));
    }

#if HAS_FIXTURES
    /// <summary>The conformance table produced by the Kotlin LocaleSelection (LocaleMatchingTable.kt).</summary>
    [Fact]
    public void MatchesKotlinConformanceTable()
    {
        using var table = JsonDocument.Parse(File.ReadAllText(Path.Combine(Fixtures.Directory, "locale-matching.json")));
        var count = 0;
        foreach (var c in table.RootElement.GetProperty("cases").EnumerateArray())
        {
            string[] Strings(string name) => c.GetProperty(name).EnumerateArray().Select(e => e.GetString()!).ToArray();
            var preferences = Strings("preferences");
            var available = Strings("available");
            var source = c.GetProperty("source").GetString()!;
            var expected = c.GetProperty("expected").GetString()!;
            var actual = LocaleSelection.Select(preferences, available, source);
            Assert.True(actual == expected, $"{c}: got '{actual}'");
            if (preferences.Length == 1)
            {
                Assert.Equal(expected, LocaleSelection.Select(preferences[0], available, source));
            }

            count++;
        }

        Assert.True(count > 500);
    }
#endif

    [Fact]
    public void SingleLocaleResultsMatchKotlinExpectations()
    {
        // Expected values from running the Kotlin LocaleSelection over the same inputs.
        Assert.Equal("fr", LocaleSelection.Select("fr_CA", Available, "en"));
        Assert.Equal("pt-BR", LocaleSelection.Select("pt-br-x-foo", Available, "en"));
        Assert.Equal("zh-Hant-TW", LocaleSelection.Select("zh-Hant-TW", Available, "en"));
        Assert.Equal("en", LocaleSelection.Select("zh-TW", Available, "en"));
        Assert.Equal("de", LocaleSelection.Select("de-u-co-phonebk", Available, "en"));
        Assert.Equal("fr", LocaleSelection.Select(" fr ", Available, "en"));
        Assert.Equal("en", LocaleSelection.Select("-", Available, "en"));
    }
}
