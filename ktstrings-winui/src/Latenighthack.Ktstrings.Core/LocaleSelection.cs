using System;
using System.Collections.Generic;

namespace Latenighthack.Ktstrings;

/// <summary>
/// Port of the Kotlin <c>LocaleSelection</c> runtime object; behavior must stay identical ("Locale matching" in
/// docs/catalogs.md). A pure string algorithm: no <c>CultureInfo</c> is involved.
/// Chooses the catalog locale for a message: exact match, then progressively less specific, then the source locale.
/// </summary>
public static class LocaleSelection
{
    private static readonly Dictionary<string, string> DeprecatedLanguages = new(StringComparer.Ordinal)
    {
        ["iw"] = "he", ["in"] = "id", ["ji"] = "yi", ["jw"] = "jv", ["mo"] = "ro",
    };

    // ASCII whitespace only (not string.Trim()), so every implementation trims the same characters.
    private static readonly char[] AsciiWhitespace = { ' ', '\t', '\n', '\v', '\f', '\r' };

    /// <summary>Selects for a single requested locale.</summary>
    public static string Select(string requestedLocale, IReadOnlyList<string> availableLocales, string sourceLocale) =>
        Match(requestedLocale, Index(availableLocales)) ?? sourceLocale;

    /// <summary>
    /// Picks the first preference (in order) that matches an available locale after truncation;
    /// falls back to <paramref name="sourceLocale"/> when none do.
    /// </summary>
    public static string Select(IReadOnlyList<string> preferences, IReadOnlyList<string> availableLocales, string sourceLocale)
    {
        var available = Index(availableLocales);
        foreach (var preference in preferences)
        {
            var match = Match(preference, available);
            if (match != null)
            {
                return match;
            }
        }

        return sourceLocale;
    }

    // Catalog tags by comparison key. If two spellings share a key, the current language code wins.
    private static Dictionary<string, string> Index(IReadOnlyList<string> availableLocales)
    {
        var result = new Dictionary<string, string>(StringComparer.Ordinal);
        foreach (var locale in availableLocales)
        {
            var lower = locale.ToLowerInvariant();
            var key = Modernize(lower);
            if (lower == key || !result.TryGetValue(key, out var existing) || existing.ToLowerInvariant() != key)
            {
                result[key] = locale;
            }
        }

        return result;
    }

    private static string Modernize(string lowercaseTag)
    {
        var dash = lowercaseTag.IndexOf('-');
        var language = dash < 0 ? lowercaseTag : lowercaseTag.Substring(0, dash);
        return DeprecatedLanguages.TryGetValue(language, out var current)
            ? current + lowercaseTag.Substring(language.Length)
            : lowercaseTag;
    }

    private static string? Match(string preference, Dictionary<string, string> available)
    {
        var candidate = Normalize(preference);
        while (!string.IsNullOrEmpty(candidate))
        {
            if (available.TryGetValue(candidate, out var match))
            {
                return match;
            }

            var dash = candidate.LastIndexOf('-');
            candidate = dash < 0 ? string.Empty : candidate.Substring(0, dash);
        }

        return null;
    }

    // The comparison key of a preference, or null when it is malformed.
    private static string? Normalize(string preference)
    {
        var parts = preference.Trim(AsciiWhitespace).Replace('_', '-').Split('-');
        for (var i = 0; i < parts.Length; i++)
        {
            var part = parts[i];
            if (part.Length < 1 || part.Length > 8 || (i == 0 && (part.Length < 2 || part.Length == 4)))
            {
                return null;
            }

            foreach (var c in part)
            {
                var letter = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
                if (!letter && (i == 0 || c < '0' || c > '9'))
                {
                    return null;
                }
            }
        }

        // Extension/private-use tags do not identify a separate catalog language.
        var extension = Array.FindIndex(parts, p => p.Length == 1);
        var kept = extension < 0 ? parts.Length : extension;
        return Modernize(string.Join("-", parts, 0, kept).ToLowerInvariant());
    }
}
