#if HAS_FIXTURES
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.Json;
using System.Xml.Linq;
using Xunit;
using Plurals = Ktstrings.Generated.Plurals;
using Shop = Ktstrings.Generated.Shop;

namespace Latenighthack.Ktstrings.Tests;

public class PluralEquivalenceTests
{
    [Fact]
    public void GeneratedCSharpRulesMatchIcu4jTable()
    {
        using var document = JsonDocument.Parse(File.ReadAllText(Fixtures.Path("plural-table.json")));
        var counts = document.RootElement.GetProperty("counts").EnumerateArray().Select(e => e.GetInt32()).ToArray();
        Assert.Contains(int.MaxValue, counts);
        var locales = 0;
        foreach (var locale in document.RootElement.GetProperty("categories").EnumerateObject())
        {
            var expected = locale.Value.EnumerateArray().Select(e => e.GetString()).ToArray();
            Assert.Equal(counts.Length, expected.Length);
            for (var i = 0; i < counts.Length; i++)
            {
                Assert.True(
                    expected[i] == Plurals.Catalog.PluralCategory(locale.Name, counts[i]),
                    $"{locale.Name} {counts[i]}: expected {expected[i]}, got {Plurals.Catalog.PluralCategory(locale.Name, counts[i])}");
            }

            locales++;
        }

        Assert.True(locales >= 15);
    }

    [Fact]
    public void NegativeCountIsRejected()
    {
        var e = Assert.Throws<ArgumentOutOfRangeException>(() => Plurals.Catalog.PluralCategory("en", -1));
        Assert.Contains("Negative plural quantity", e.Message);
        Assert.Throws<ArgumentOutOfRangeException>(() => Plurals.Catalog.PluralCategory("en", int.MinValue));
    }

    [Fact]
    public void UnknownLocaleIsRejected() => Assert.Throws<ArgumentException>(() => Plurals.Catalog.PluralCategory("xx", 1));
}

/// <summary>Runs the generated typed accessors end to end over the generated .resw files (no MRT; Windows tests cover MRT).</summary>
[Collection("GlobalStrings")]
public class GeneratedStringsTests
{
    private sealed class ReswLookup : IResourceLookup
    {
        private readonly Dictionary<string, Dictionary<string, string>> byLocale = new();

        public ReswLookup(string stringsDirectory)
        {
            foreach (var dir in Directory.GetDirectories(stringsDirectory))
            {
                var doc = XDocument.Load(Path.Combine(dir, "Resources.resw"));
                byLocale[Path.GetFileName(dir)] = doc.Root!.Elements("data")
                    .ToDictionary(d => d.Attribute("name")!.Value, d => d.Element("value")!.Value);
            }
        }

        public string? Lookup(string resourceName, string locale) =>
            byLocale.TryGetValue(locale, out var values) && values.TryGetValue(resourceName, out var v) ? v : null;
    }

    private static readonly ReswLookup Lookup = new(Fixtures.Path("shop/windows/Strings"));

    private static void Use(params string[] preferences)
    {
        Shop.Strings.Resolver = new LookupResolver(Lookup);
        Shop.Strings.Preferences = preferences;
    }

    [Fact]
    public void ResolverMustBeSet()
    {
        Shop.Strings.Resolver = null;
        Assert.Throws<InvalidOperationException>(() => Shop.Strings.ResolverText());
    }

    [Fact]
    public void SourceLocaleReordersAndGroupsIntegers()
    {
        Use("en-US");
        Assert.Equal("Hi Ann, 1,234,567 new", Shop.Strings.Welcome("Ann", 1234567));
    }

    [Fact]
    public void TranslationRepeatsAndReorders()
    {
        Use("de-AT", "en");
        Assert.Equal("1.234.567 neu: Hallo Ann (1.234.567)", Shop.Strings.Welcome("Ann", 1234567));
    }

    [Fact]
    public void WholeMessageFallbackPerMessage()
    {
        // Only the source and ru translate items.count; welcome has no ru, so it falls back to en for that message only.
        Use("ru");
        Assert.Equal("Hi Ann, 3 new", Shop.Strings.Welcome("Ann", 3));
        Assert.Equal("3 предмета", Shop.Strings.ItemsCount(3));
    }

    [Theory]
    [InlineData(1, "1 предмет")]
    [InlineData(2, "2 предмета")]
    [InlineData(5, "5 предметов")]
    [InlineData(11, "11 предметов")]
    [InlineData(21, "21 предмет")]
    [InlineData(0, "0 предметов")]
    public void RussianPluralCategories(int count, string expected)
    {
        Use("ru-RU");
        Assert.Equal(expected, Shop.Strings.ItemsCount(count));
    }

    [Fact]
    public void EnglishPlural()
    {
        Use("en");
        Assert.Equal("1 item", Shop.Strings.ItemsCount(1));
        Assert.Equal("0 items", Shop.Strings.ItemsCount(0));
        Assert.Throws<ArgumentOutOfRangeException>(() => Shop.Strings.ItemsCount(-1));
    }

    [Fact]
    public void ArabicTranslationUsesCultureNumbers()
    {
        Use("ar-EG");
        var n = 1234.ToString("N0", System.Globalization.CultureInfo.GetCultureInfo("ar"));
        Assert.Equal($"مرحبا Ann {n}", Shop.Strings.Welcome("Ann", 1234));
    }

    [Fact]
    public void LiteralBracesAndKeywordArguments()
    {
        Use("en");
        Assert.Equal("100% {x} & <b>", Shop.Strings.LiteralSyntax());
        Assert.Equal("a/b/3", Shop.Strings.Keywords("a", "b", 3));
        Assert.Equal("resolver message", Shop.Strings.ResolverText());
    }

    [Fact]
    public void SelectLocaleAndAvailability()
    {
        Assert.Equal(new[] { "en", "de", "ru" }, Shop.Catalog.AvailableLocales("items.count"));
        Assert.Empty(Shop.Catalog.AvailableLocales("nope"));
        Assert.Equal("de", Shop.Catalog.SelectLocale("welcome", new[] { "fr", "de-CH" }));
        Assert.Equal("en", Shop.Catalog.SelectLocale("welcome", new[] { "fr" }));
        Assert.Equal("en", Shop.Catalog.SourceLocale);
    }

    [Fact]
    public void MissingResourceReturnsKeyAndLogsOnce()
    {
        var log = new List<string>();
        Shop.Strings.Resolver = new LookupResolver(new ReswLookup(Fixtures.Path("shop/windows/Strings")) , log.Add);
        Shop.Strings.Preferences = new[] { "en" };
        // Simulate a catalog/host mismatch: a lookup that has no entries at all.
        Shop.Strings.Resolver = new LookupResolver(new EmptyLookup(), log.Add);
        Assert.Equal("shop.resolver", Shop.Strings.ResolverText());
        Assert.Equal("shop.resolver", Shop.Strings.ResolverText());
        Assert.Single(log);
    }

    private sealed class EmptyLookup : IResourceLookup
    {
        public string? Lookup(string resourceName, string locale) => null;
    }
}

[CollectionDefinition("GlobalStrings", DisableParallelization = true)]
public class GlobalStringsCollection
{
}
#endif
