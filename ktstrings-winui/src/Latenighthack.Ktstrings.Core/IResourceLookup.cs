using System.Collections.Generic;

namespace Latenighthack.Ktstrings;

/// <summary>Reads one raw resource value. Implemented over MRT Core in <c>Latenighthack.Ktstrings.WinUI</c>, and by fakes in tests.</summary>
public interface IResourceLookup
{
    /// <summary>The value of resource <paramref name="resourceName"/> (already escaped by <see cref="ResourceNames"/>) in exactly <paramref name="locale"/>, or null if absent.</summary>
    string? Lookup(string resourceName, string locale);
}

/// <summary>Resolves a ktstrings key to a final string. Implemented by <c>KtstringsResolver</c>; generated <c>Strings</c> classes call it.</summary>
public interface IKtstringsResolver
{
    string Resolve(string key, string locale, IReadOnlyList<object> arguments);
}
