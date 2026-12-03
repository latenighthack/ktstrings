using System;
using System.IO;
using System.Linq;
using System.Reflection;
using Latenighthack.Ktstrings;
using Microsoft.Windows.ApplicationModel.Resources;
using Xunit;
using Catalog = Ktstrings.Generated.Appleproof;

namespace Ktstrings.Integration;

internal static class Pri
{
    public static string File =>
        typeof(Pri).Assembly.GetCustomAttributes<AssemblyMetadataAttribute>().First(a => a.Key == "KtstringsPri").Value!;
}

/// <summary>Runs only on Windows, once makepri has built the .pri; otherwise skipped.</summary>
public sealed class WindowsFactAttribute : FactAttribute
{
    public WindowsFactAttribute()
    {
        if (!OperatingSystem.IsWindows())
        {
            Skip = "MRT Core tests need Windows";
        }
        else if (!System.IO.File.Exists(Pri.File))
        {
            Skip = $"{Pri.File} not found; run scripts/verify-desktop-winui.ps1";
        }
    }
}

[Collection("GlobalStrings")]
public class MrtSharedCasesTests
{
    private static KtstringsResolver Create() => new(new ResourceManager(Pri.File));

    /// <summary>The packaged KtstringsResolver (MRT Core, Language qualifier = Kotlin's locale) over every shared case.</summary>
    [WindowsFact]
    public void ResolverWithKotlinDesktopTextThroughMrt() => PriDiagnostics.Explain(Pri.File, () =>
    {
        var resolver = Create();
        foreach (var c in Inputs.Load())
        {
            var actual = c.Kind == "literal"
                ? c.DesktopText.GetProperty("text").GetString()!
                : resolver.Resolve(
                    c.DesktopText.GetProperty("key").GetString()!,
                    c.DesktopText.GetProperty("locale").GetString()!,
                    Inputs.Arguments(c.DesktopText));
            c.AssertResult(actual);
        }
    });

    /// <summary>The generated static Strings class over MRT Core.</summary>
    [WindowsFact]
    public void GeneratedStringsThroughMrt() => PriDiagnostics.Explain(Pri.File, () =>
    {
        Catalog.Strings.Resolver = Create();
        foreach (var c in Inputs.Load().Where(c => !c.Message.StartsWith('$')))
        {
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
