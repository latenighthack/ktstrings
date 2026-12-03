using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;

namespace Latenighthack.Ktstrings;

/// <summary>Formats a generated <c>.resw</c> value (a .NET composite format string) for a locale.</summary>
public static class KtstringsFormatter
{
    /// <summary>
    /// <c>string.Format(culture, pattern, arguments)</c> with <c>culture = CultureInfo.GetCultureInfo(locale)</c>.
    /// Integer arguments are rendered as plain ASCII digits with no grouping (invariant "D", '-' sign) in every locale, as on
    /// Android (<c>%d</c>) and React. Strings are inserted unchanged.
    /// An unknown locale falls back to the invariant culture.
    /// </summary>
    public static string Format(string pattern, string locale, IReadOnlyList<object> arguments)
    {
        var culture = CultureFor(locale);
        var values = new object[arguments.Count];
        for (var i = 0; i < values.Length; i++)
        {
            var argument = arguments[i];
            values[i] = argument is int or long or short or byte or sbyte or uint or ulong or ushort
                ? ((IFormattable)argument).ToString("D", CultureInfo.InvariantCulture)
                : argument;
        }

        return string.Format(culture, pattern, values);
    }

    internal static CultureInfo CultureFor(string locale)
    {
        try
        {
            return CultureInfo.GetCultureInfo(locale.Replace('_', '-'));
        }
        catch (CultureNotFoundException)
        {
            return CultureInfo.InvariantCulture;
        }
    }
}
