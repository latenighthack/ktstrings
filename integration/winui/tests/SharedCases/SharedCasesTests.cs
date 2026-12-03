using System;
using System.IO;
using System.Linq;
using Latenighthack.Ktstrings;
using Xunit;
using Catalog = Ktstrings.Generated.Appleproof;

namespace Ktstrings.Integration;

[Collection("GlobalStrings")]
public class SharedCasesTests
{
    private static readonly ReswLookup Lookup = new(Path.Combine(Inputs.Output, "Strings"));
    private static readonly System.Collections.Generic.IReadOnlyList<SharedCase> Cases = Inputs.Load();

    public static TheoryData<string> Ids()
    {
        var data = new TheoryData<string>();
        foreach (var c in Cases)
        {
            data.Add(c.Id);
        }

        return data;
    }

    private static SharedCase Get(string id) => Cases.Single(c => c.Id == id);

    [Fact]
    public void CasesCoverEveryMessageAndLocale()
    {
        Assert.True(Cases.Count > 20);
        Assert.Contains(Cases, c => c.Locale == "ar");
        Assert.Contains(Cases, c => c.Locale == "ru");
    }

    [Theory]
    [MemberData(nameof(Ids))]
    public void KotlinChoseTheExpectedKeyAndLocale(string id)
    {
        var c = Get(id);
        if (c.Kind == "literal")
        {
            Assert.Equal("literal", c.DesktopText.GetProperty("kind").GetString());
            return;
        }

        Assert.Equal(c.Key, c.DesktopText.GetProperty("key").GetString());
        Assert.Equal(c.Locale, c.DesktopText.GetProperty("locale").GetString());
    }

    /// <summary>The Core LookupResolver with a .resw-reading IResourceLookup, resolving what Kotlin's toDesktopText produced.</summary>
    [Theory]
    [MemberData(nameof(Ids))]
    public void ResolverWithKotlinDesktopText(string id)
    {
        var c = Get(id);
        string actual;
        if (c.Kind == "literal")
        {
            actual = c.DesktopText.GetProperty("text").GetString()!;
        }
        else
        {
            var resolver = new LookupResolver(Lookup);
            actual = resolver.Resolve(
                c.DesktopText.GetProperty("key").GetString()!,
                c.DesktopText.GetProperty("locale").GetString()!,
                Inputs.Arguments(c.DesktopText));
        }

        c.AssertResult(actual);
    }

    /// <summary>The generated static Strings class (C# plural rules and locale selection) over the same .resw files.</summary>
    [Theory]
    [MemberData(nameof(Ids))]
    public void GeneratedStringsAccessors(string id)
    {
        var c = Get(id);
        if (c.Message.StartsWith('$'))
        {
            return;
        }

        Catalog.Strings.Resolver = new LookupResolver(Lookup);
        Catalog.Strings.Preferences = c.Preferences;
        var a = c.Arguments;
        var actual = c.Message switch
        {
            "welcome" => Catalog.Strings.Welcome((string)a[0]),
            "items.count" => Catalog.Strings.ItemsCount((int)a[0]),
            "reordered" => Catalog.Strings.Reordered((string)a[0], (int)a[1]),
            "literal" => Catalog.Strings.Literal(),
            _ => throw new InvalidOperationException($"Unknown message {c.Message}"),
        };
        c.AssertResult(actual);
    }
}
