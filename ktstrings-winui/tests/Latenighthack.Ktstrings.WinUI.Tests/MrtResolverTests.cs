using System;
using System.IO;
using System.Linq;
using System.Reflection;
using Microsoft.Windows.ApplicationModel.Resources;
using Xunit;

namespace Latenighthack.Ktstrings.WinUI.Tests;

/// <summary>Runs only on Windows, when scripts/verify-windows.ps1 has built build/pri/shop.pri with makepri; otherwise skipped.</summary>
public sealed class WindowsFactAttribute : FactAttribute
{
    public WindowsFactAttribute()
    {
        if (!OperatingSystem.IsWindows())
        {
            Skip = "MRT Core tests need Windows";
        }
        else if (!File.Exists(MrtResolverTests.PriFile))
        {
            Skip = $"{MrtResolverTests.PriFile} not found; run scripts/verify-windows.ps1";
        }
    }
}

public class MrtResolverTests
{
    public static string PriFile =>
        Path.Combine(
            typeof(MrtResolverTests).Assembly.GetCustomAttributes<AssemblyMetadataAttribute>().First(a => a.Key == "PriDirectory").Value!,
            "shop.pri");

    private static KtstringsResolver Create(Action<string>? log = null) =>
        new(new ResourceManager(PriFile), ResourceNames.DefaultSubtree, log);

    [WindowsFact]
    public void ReadsSourceLocaleThroughMrt() =>
        Assert.Equal("Hi Ann, 3 new", Create().Resolve("shop.welcome", "en", new object[] { "Ann", 3 }));

    [WindowsFact]
    public void ReadsTranslationAndReorders() =>
        Assert.Equal("1.234 neu: Hallo Ann (1.234)", Create().Resolve("shop.welcome", "de", new object[] { "Ann", 1234 }));

    [WindowsFact]
    public void ReadsPluralCategoryKeysAndNonLatinText()
    {
        var resolver = Create();
        Assert.Equal("3 предмета", resolver.Resolve("shop.items.count_few", "ru", new object[] { 3 }));
        Assert.Equal("5 предметов", resolver.Resolve("shop.items.count_many", "ru", new object[] { 5 }));
        Assert.Equal("1 item", resolver.Resolve("shop.items.count_one", "en", new object[] { 1 }));
    }

    [WindowsFact]
    public void BracesAndPercentSurvive() =>
        Assert.Equal("100% {x} & <b>", Create().Resolve("shop.literal.syntax", "en", Array.Empty<object>()));

    [WindowsFact]
    public void UnknownKeyReturnsKeyAndLogsOnce()
    {
        var log = new System.Collections.Generic.List<string>();
        var resolver = Create(log.Add);
        Assert.Equal("shop.nothing", resolver.Resolve("shop.nothing", "en", Array.Empty<object>()));
        Assert.Equal("shop.nothing", resolver.Resolve("shop.nothing", "en", Array.Empty<object>()));
        Assert.Single(log);
    }

    [WindowsFact]
    public void WrongSubtreeIsMissing()
    {
        var log = new System.Collections.Generic.List<string>();
        var resolver = new KtstringsResolver(new ResourceManager(PriFile), "Nope", log.Add);
        Assert.Equal("shop.welcome", resolver.Resolve("shop.welcome", "en", new object[] { "A", 1 }));
        Assert.Single(log);
    }
}
