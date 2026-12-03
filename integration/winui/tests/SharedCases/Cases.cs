using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Text.Json;
using System.Xml.Linq;

namespace Ktstrings.Integration;

/// <summary>One entry of integration/shared/cases.json together with the DesktopText Kotlin produced for it.</summary>
public sealed record SharedCase(
    string Id,
    string Message,
    object[] Arguments,
    string[] Preferences,
    string? Locale,
    string? Key,
    string? Expected,
    string? ExpectedSuffix,
    string Kind,
    JsonElement DesktopText)
{
    public void AssertResult(string actual)
    {
        if (ExpectedSuffix is not null)
        {
            if (!actual.EndsWith(ExpectedSuffix, StringComparison.Ordinal))
            {
                throw new Xunit.Sdk.XunitException($"{Id}: '{actual}' does not end with '{ExpectedSuffix}'");
            }
        }
        else if (actual != Expected)
        {
            throw new Xunit.Sdk.XunitException($"{Id}: expected '{Expected}', got '{actual}'");
        }
    }

    public override string ToString() => Id;
}

internal static class Inputs
{
    private static string Metadata(string key) =>
        typeof(Inputs).Assembly.GetCustomAttributes<AssemblyMetadataAttribute>().First(a => a.Key == key).Value!;

    public static string Output => Metadata("KtstringsOutput");

    public static IReadOnlyList<SharedCase> Load()
    {
        using var cases = JsonDocument.Parse(File.ReadAllText(Metadata("KtstringsCases")));
        using var desktop = JsonDocument.Parse(File.ReadAllText(Metadata("KtstringsDesktopText")));
        var byId = desktop.RootElement.EnumerateArray().ToDictionary(e => e.GetProperty("id").GetString()!, e => e.Clone());
        var result = new List<SharedCase>();
        foreach (var c in cases.RootElement.GetProperty("cases").EnumerateArray())
        {
            string? Text(string name) => c.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;
            var id = Text("id")!;
            result.Add(new SharedCase(
                id,
                Text("message")!,
                c.GetProperty("arguments").EnumerateArray().Select(Argument).ToArray(),
                c.GetProperty("preferences").EnumerateArray().Select(e => e.GetString()!).ToArray(),
                Text("locale"),
                Text("key"),
                Text("expected"),
                Text("expectedSuffix"),
                Text("kind") ?? "resource",
                byId[id]));
        }

        if (result.Count != byId.Count)
        {
            throw new InvalidOperationException("desktop-text.json does not match cases.json; run `./gradlew writeDesktopText`");
        }

        return result;
    }

    public static object Argument(JsonElement e) => e.ValueKind == JsonValueKind.String ? e.GetString()! : e.GetInt32();

    public static object[] Arguments(JsonElement desktopText) => desktopText.GetProperty("arguments").EnumerateArray().Select(Argument).ToArray();
}

/// <summary>An IResourceLookup that reads the generated Strings/&lt;locale&gt;/Resources.resw files directly.</summary>
internal sealed class ReswLookup : Latenighthack.Ktstrings.IResourceLookup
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
