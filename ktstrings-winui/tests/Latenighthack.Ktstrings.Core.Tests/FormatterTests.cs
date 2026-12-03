using System.Globalization;
using Xunit;

namespace Latenighthack.Ktstrings.Tests;

public class FormatterTests
{
    [Fact]
    public void Plain() => Assert.Equal("Hi Ann", KtstringsFormatter.Format("Hi {0}", "en", new object[] { "Ann" }));

    [Fact]
    public void Reorders() =>
        Assert.Equal("b a", KtstringsFormatter.Format("{1} {0}", "en", new object[] { "a", "b" }));

    [Fact]
    public void Repeats() =>
        Assert.Equal("x x x", KtstringsFormatter.Format("{0} {0} {0}", "en", new object[] { "x" }));

    [Fact]
    public void Omits() =>
        Assert.Equal("only b", KtstringsFormatter.Format("only {1}", "en", new object[] { "a", "b" }));

    [Fact]
    public void BraceEscapes() =>
        Assert.Equal("{x} 5 {y}", KtstringsFormatter.Format("{{x}} {0} {{y}}", "en", new object[] { "5", }));

    [Fact]
    public void PercentIsLiteral() =>
        Assert.Equal("100% of 7", KtstringsFormatter.Format("100% of {0}", "en", new object[] { 7 }));

    [Fact]
    public void IntegersUseCultureGrouping()
    {
        Assert.Equal("1.234.567", KtstringsFormatter.Format("{0}", "de-DE", new object[] { 1234567 }));
        Assert.Equal("1,234,567", KtstringsFormatter.Format("{0}", "en-US", new object[] { 1234567 }));
        Assert.Equal("-12", KtstringsFormatter.Format("{0}", "en", new object[] { -12 }));
        Assert.Equal("2,147,483,647", KtstringsFormatter.Format("{0}", "en", new object[] { int.MaxValue }));
    }

    [Fact]
    public void ArabicUsesArabicCulture()
    {
        var expected = 1234567.ToString("N0", CultureInfo.GetCultureInfo("ar"));
        Assert.Equal($"[{expected}]", KtstringsFormatter.Format("[{0}]", "ar", new object[] { 1234567 }));
    }

    [Fact]
    public void StringsAreInsertedUnchanged() =>
        Assert.Equal("1234567", KtstringsFormatter.Format("{0}", "de-DE", new object[] { "1234567" }));

    [Fact]
    public void UnderscoreLocaleAndUnknownLocale()
    {
        Assert.Equal("1.234", KtstringsFormatter.Format("{0}", "de_DE", new object[] { 1234 }));
        Assert.Equal("1,234", KtstringsFormatter.Format("{0}", "not a locale!", new object[] { 1234 }));
    }

    [Fact]
    public void MissingArgumentThrows() =>
        Assert.Throws<System.FormatException>(() => KtstringsFormatter.Format("{1}", "en", new object[] { "a" }));
}
