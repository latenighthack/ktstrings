using System;
using System.Text;

namespace Latenighthack.Ktstrings;

/// <summary>
/// Maps a ktstrings logical key (<c>namespace.id</c> or <c>namespace.id_category</c>) to the <c>.resw</c> resource name.
/// Mirrors the compiler's <c>WindowsNames.resourceName</c> exactly: a-z and 0-9 are kept, A-Z becomes '_' + lowercase,
/// '_' becomes "__" and '.' becomes "_0".
/// </summary>
public static class ResourceNames
{
    /// <summary>The default subtree (the <c>.resw</c> file name without extension) resources are mounted under.</summary>
    public const string DefaultSubtree = "Resources";

    public static string ResourceName(string key)
    {
        var builder = new StringBuilder(key.Length + 8);
        foreach (var c in key)
        {
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'))
            {
                builder.Append(c);
            }
            else if (c >= 'A' && c <= 'Z')
            {
                builder.Append('_').Append((char)(c + 32));
            }
            else if (c == '_')
            {
                builder.Append("__");
            }
            else if (c == '.')
            {
                builder.Append("_0");
            }
            else
            {
                throw new ArgumentException($"Unsupported character '{c}' in resource key '{key}'", nameof(key));
            }
        }

        return builder.ToString();
    }
}
