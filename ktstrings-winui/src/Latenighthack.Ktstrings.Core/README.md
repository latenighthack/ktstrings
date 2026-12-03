# Latenighthack.Ktstrings.Core

Platform-neutral part of the ktstrings .NET runtime (`net8.0`): `LocaleSelection` (the ktstrings "Locale matching" rule), `ResourceNames`,
`KtstringsFormatter`, `MissingResource` and `IKtstringsResolver` / `IResourceLookup`. Most apps reference
`Latenighthack.Ktstrings.WinUI`, which depends on this package.

Integer arguments are printed as plain ASCII digits with no grouping in every locale, the same as Android and React
(Apple groups them by locale).
