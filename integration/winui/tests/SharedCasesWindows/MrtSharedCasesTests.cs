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
    public void ResolverWithKotlinDesktopTextThroughMrt()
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
    }

    /// <summary>The generated static Strings class over MRT Core.</summary>
    [WindowsFact]
    public void GeneratedStringsThroughMrt()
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
    }
}
