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
    public void ReadsSourceLocaleThroughMrt() => PriDiagnostics.Explain(PriFile, () =>
        Assert.Equal("Hi Ann, 3 new", Create().Resolve("shop.welcome", "en", new object[] { "Ann", 3 })));

    [WindowsFact]
    public void ReadsTranslationAndReorders() => PriDiagnostics.Explain(PriFile, () =>
        Assert.Equal("1.234 neu: Hallo Ann (1.234)", Create().Resolve("shop.welcome", "de", new object[] { "Ann", 1234 })));

    [WindowsFact]
    public void ReadsPluralCategoryKeysAndNonLatinText() => PriDiagnostics.Explain(PriFile, () =>
    {
        var resolver = Create();
        Assert.Equal("3 предмета", resolver.Resolve("shop.items.count_few", "ru", new object[] { 3 }));
        Assert.Equal("5 предметов", resolver.Resolve("shop.items.count_many", "ru", new object[] { 5 }));
        Assert.Equal("1 item", resolver.Resolve("shop.items.count_one", "en", new object[] { 1 }));
    });

    [WindowsFact]
    public void BracesAndPercentSurvive() => PriDiagnostics.Explain(PriFile, () =>
        Assert.Equal("100% {x} & <b>", Create().Resolve("shop.literal.syntax", "en", Array.Empty<object>())));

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
    public void WrongSubtreeIsMissing() => PriDiagnostics.Explain(PriFile, () =>
    {
        var log = new System.Collections.Generic.List<string>();
        var resolver = new KtstringsResolver(new ResourceManager(PriFile), "Nope", log.Add);
        Assert.Equal("shop.welcome", resolver.Resolve("shop.welcome", "en", new object[] { "A", 1 }));
        Assert.Single(log);
    });
}

/// <summary>What MRT Core sees in the PRI, appended to a failing test so the CI log explains itself.</summary>
internal static class PriDiagnostics
{
    public static T Explain<T>(string priFile, Func<T> test)
    {
        try
        {
            return test();
        }
        catch (Exception e)
        {
            throw new Xunit.Sdk.XunitException($"{e}\n{Describe(priFile)}");
        }
    }

    public static void Explain(string priFile, Action test) =>
        Explain(priFile, () =>
        {
            test();
            return true;
        });

    private static string Describe(string priFile)
    {
        var text = new System.Text.StringBuilder($"PRI: {priFile}\n");
        try
        {
            foreach (var file in Directory.GetFiles(Path.GetDirectoryName(priFile)!, "*.pri"))
            {
                text.AppendLine($"  file {Path.GetFileName(file)} ({new FileInfo(file).Length} bytes)");
            }

            var manager = new ResourceManager(priFile);
            var map = manager.MainResourceMap;
            text.AppendLine($"  Resources subtree present: {map.TryGetSubtree("Resources") is not null}");
            text.AppendLine($"  MainResourceMap.ResourceCount: {map.ResourceCount}");
            for (uint i = 0; i < Math.Min(map.ResourceCount, 100u); i++)
            {
                var context = manager.CreateResourceContext();
                var values = new System.Collections.Generic.List<string>();
                var name = "?";
                foreach (var language in new[] { "en", "de", "ru" })
                {
                    context.QualifierValues["Language"] = language;
                    try
                    {
                        var entry = map.GetValueByIndex(i, context);
                        name = entry.Key;
                        values.Add($"{language}={entry.Value?.ValueAsString}");
                    }
                    catch (Exception e)
                    {
                        values.Add($"{language}: {e.Message.Trim()}");
                    }
                }

                text.AppendLine($"  [{i}] {name}: {string.Join(" | ", values)}");
            }
        }
        catch (Exception e)
        {
            text.AppendLine($"  could not describe the PRI: {e}");
        }

        return text.ToString();
    }
}
