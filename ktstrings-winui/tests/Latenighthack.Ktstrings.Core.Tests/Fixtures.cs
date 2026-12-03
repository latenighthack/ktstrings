using System;
using System.IO;
using System.Linq;
using System.Reflection;

namespace Latenighthack.Ktstrings.Tests;

internal static class Fixtures
{
    public static string Directory =>
        typeof(Fixtures).Assembly.GetCustomAttributes<AssemblyMetadataAttribute>().First(a => a.Key == "Fixtures").Value!;

    public static string Path(string relative) => System.IO.Path.Combine(Directory, relative);
}
