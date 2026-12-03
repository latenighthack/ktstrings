using System;
using System.Collections.Generic;

namespace Latenighthack.Ktstrings;

/// <summary>
/// Port of the Kotlin <c>LocaleSelection</c> runtime object; behavior must stay identical.
/// Chooses the catalog locale for a message: exact match, then progressively less specific, then the source locale.
/// </summary>
public static class LocaleSelection
{
    private const string NoMatch = "\u0000no-match";

    /// <summary>Selects for a single requested locale.</summary>
    public static string Select(string requestedLocale, IReadOnlyList<string> availableLocales, string sourceLocale)
    {
        // Kotlin: availableLocales.associateBy { it.lowercase() } — the last duplicate wins.
        var available = new Dictionary<string, string>();
        foreach (var locale in availableLocales)
        {
            available[locale.ToLowerInvariant()] = locale;
        }

        var candidate = KotlinTrim(requestedLocale.Replace('_', '-'));
        // Extension/private-use tags do not identify a separate catalog language.
        var parts = candidate.Split('-');
        var extension = Array.FindIndex(parts, p => p.Length == 1);
        if (extension >= 0)
        {
            candidate = string.Join("-", parts, 0, extension);
        }

        while (candidate.Length > 0)
        {
            if (available.TryGetValue(candidate.ToLowerInvariant(), out var match))
            {
                return match;
            }

            var dash = candidate.LastIndexOf('-');
            candidate = dash < 0 ? string.Empty : candidate.Substring(0, dash);
        }

        return sourceLocale;
    }

    /// <summary>
    /// Picks the first preference (in order) that matches an available locale after truncation;
    /// falls back to <paramref name="sourceLocale"/> when none do.
    /// </summary>
    public static string Select(IReadOnlyList<string> preferences, IReadOnlyList<string> availableLocales, string sourceLocale)
    {
        foreach (var preference in preferences)
        {
            var selected = Select(preference, availableLocales, NoMatch);
            if (selected != NoMatch)
            {
                return selected;
            }
        }

        return sourceLocale;
    }

    // Kotlin String.trim() removes Char.isWhitespace() characters; string.Trim() removes char.IsWhiteSpace().
    private static string KotlinTrim(string value) => value.Trim();
}
