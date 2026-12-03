using System;
using System.Collections.Concurrent;
using System.Diagnostics;

namespace Latenighthack.Ktstrings;

/// <summary>
/// A missing resource is a programming error (the catalog guarantees coverage after locale selection). It is logged once per key
/// and the key itself is returned, matching the other platforms.
/// </summary>
public sealed class MissingResource
{
    private readonly ConcurrentDictionary<string, bool> reported = new();
    private readonly Action<string> log;

    /// <param name="log">Receives one message per distinct key. Defaults to <see cref="Trace.TraceError(string)"/>.</param>
    public MissingResource(Action<string>? log = null)
    {
        this.log = log ?? (message => Trace.TraceError(message));
    }

    /// <summary>Logs (first time only) and returns <paramref name="key"/>.</summary>
    public string Handle(string key, string locale)
    {
        if (reported.TryAdd(key, true))
        {
            log($"ktstrings: missing resource '{key}' for locale '{locale}'");
        }

        return key;
    }
}
