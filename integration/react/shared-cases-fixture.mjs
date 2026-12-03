// Runs the cases of integration/shared/cases.json that list "react" against the installed package. The React catalog
// (integration/react/localization) is a subset of the shared one: welcome en/fr/ar and items.count en, so only cases
// whose result does not depend on the other locales list "react". Copied next to verify.mjs's temporary consumer;
// __PACKAGE__ is replaced by the generated package name and the cases file path is argv[2].
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
import {createInstance} from 'i18next';
import {messages,literal,registerKtstrings,resolveText} from '__PACKAGE__';
const shared = JSON.parse(await readFile(process.argv[2],'utf8'));
const i18n=createInstance();
registerKtstrings(i18n);
await i18n.init({lng:'en',fallbackLng:'en',initImmediate:false,interpolation:{escapeValue:true},keySeparator:'.'});
const build = {
  'welcome': a => messages.welcome({name:a[0]}),
  'items.count': a => messages.itemsCount({count:a[0]}),
  '$literalText': a => literal(a[0]),
};
let ran = 0;
for (const c of shared.cases.filter(c => c.platforms.includes('react'))) {
  assert.ok(build[c.message], `${c.id}: no React builder for ${c.message}`);
  const expected = c.overrides?.react ?? c.expected;
  const value = build[c.message](c.arguments);
  let actual;
  if (c.preferences.length > 1) {
    // resolveText takes one locale. A list can only be given to i18next itself (as its language detectors do with
    // navigator.languages); resolveText then reads instance.language.
    await i18n.changeLanguage(c.preferences);
    actual = resolveText(i18n, value);
    await i18n.changeLanguage('en');
  } else {
    actual = resolveText(i18n, value, c.preferences[0]);
  }
  assert.equal(actual, expected, c.id);
  ran++;
}
assert.ok(ran >= 8, `only ${ran} shared cases ran`);
console.log(`React resolved ${ran} shared cases from integration/shared/cases.json`);
