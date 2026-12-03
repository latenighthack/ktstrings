using System;
using System.IO;
using System.Text.Json;
using Xunit;

namespace Latenighthack.Ktstrings.Tests;

public class ResourceNamesTests
{
    [Theory]
    [InlineData("checkout.itemCount_one", "checkout_0item_count__one")]
    [InlineData("shop.welcome", "shop_0welcome")]
    [InlineData("A", "_a")]
    [InlineData("_", "__")]
    [InlineData("a.b", "a_0b")]
    public void Mapping(string key, string expected) => Assert.Equal(expected, ResourceNames.ResourceName(key));

    [Theory]
    [InlineData("a b")]
    [InlineData("a-b")]
    [InlineData("é")]
    public void UnsupportedCharactersThrow(string key) => Assert.Throws<ArgumentException>(() => ResourceNames.ResourceName(key));

    [Fact]
    public void AlphabetOnlyLowerAndUnderscoreAndDigits()
    {
        var name = ResourceNames.ResourceName("App.Title.Long_Name_other");
        Assert.Matches("^[a-z0-9_]+$", name);
    }

#if HAS_FIXTURES
    [Fact]
    public void MatchesCompilerWindowsNames()
    {
        using var document = JsonDocument.Parse(File.ReadAllText(Fixtures.Path("resource-names.json")));
        var count = 0;
        foreach (var entry in document.RootElement.EnumerateArray())
        {
            Assert.Equal(entry.GetProperty("name").GetString(), ResourceNames.ResourceName(entry.GetProperty("key").GetString()!));
            count++;
        }

        Assert.True(count >= 10);
    }
#endif
}
