using System.Collections.Generic;
using Xunit;

namespace Latenighthack.Ktstrings.Tests;

public class ResolverTests
{
    private sealed class FakeLookup : IResourceLookup
    {
        public readonly Dictionary<(string, string), string> Values = new();
        public readonly List<(string, string)> Calls = new();

        public string? Lookup(string resourceName, string locale)
        {
            Calls.Add((resourceName, locale));
            return Values.TryGetValue((resourceName, locale), out var value) ? value : null;
        }
    }

    [Fact]
    public void LooksUpEscapedNameInExactLocaleAndFormats()
    {
        var lookup = new FakeLookup();
        lookup.Values[("shop_0welcome", "de-DE")] = "{1} neu, {0}";
        var resolver = new LookupResolver(lookup);
        Assert.Equal("1.234 neu, Ann", resolver.Resolve("shop.welcome", "de-DE", new object[] { "Ann", 1234 }));
        Assert.Equal(new[] { ("shop_0welcome", "de-DE") }, lookup.Calls);
    }

    [Fact]
    public void LocaleIsNotFallenBack()
    {
        var lookup = new FakeLookup();
        lookup.Values[("a", "en")] = "english";
        var log = new List<string>();
        var resolver = new LookupResolver(lookup, log.Add);
        Assert.Equal("a", resolver.Resolve("a", "de", new object[0]));
        Assert.Single(log);
    }

    [Fact]
    public void MissingKeyLogsOncePerKeyAndReturnsKey()
    {
        var log = new List<string>();
        var resolver = new LookupResolver(new FakeLookup(), log.Add);
        for (var i = 0; i < 3; i++)
        {
            Assert.Equal("shop.gone", resolver.Resolve("shop.gone", "en", new object[0]));
        }

        Assert.Equal("shop.other", resolver.Resolve("shop.other", "en", new object[0]));
        Assert.Equal(2, log.Count);
        Assert.Contains("shop.gone", log[0]);
    }

    [Fact]
    public void DefaultLoggerDoesNotThrow()
    {
        // Default logger must not throw.
        var missing = new MissingResource();
        Assert.Equal("k", missing.Handle("k", "en"));
        Assert.Equal("k", missing.Handle("k", "en"));
    }
}
