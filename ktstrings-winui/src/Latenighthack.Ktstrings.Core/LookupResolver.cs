using System;
using System.Collections.Generic;

namespace Latenighthack.Ktstrings;

/// <summary>The platform-independent resolve logic: name escaping, lookup, missing-key handling and formatting.</summary>
public class LookupResolver : IKtstringsResolver
{
    private readonly IResourceLookup lookup;
    private readonly MissingResource missing;

    public LookupResolver(IResourceLookup lookup, Action<string>? log = null)
    {
        this.lookup = lookup ?? throw new ArgumentNullException(nameof(lookup));
        missing = new MissingResource(log);
    }

    public string Resolve(string key, string locale, IReadOnlyList<object> arguments)
    {
        var value = lookup.Lookup(ResourceNames.ResourceName(key), locale);
        return value is null ? missing.Handle(key, locale) : KtstringsFormatter.Format(value, locale, arguments);
    }
}
