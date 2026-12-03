import { mkdtemp, writeFile, readFile, rm, mkdir, access } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { resolve, join } from 'node:path';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const generated = process.argv[2] || process.env.KTSTRINGS_REACT_PACKAGE;
if (!generated) throw new Error('Provide a generated npm package directory: npm test -- /path/to/react');
const temporary = await mkdtemp(join(tmpdir(), 'ktstrings-npm-'));
const run = (command,args,cwd=temporary) => execFileSync(command,args,{cwd,stdio:'inherit'});
try {
  const pack = JSON.parse(execFileSync('npm',['pack','--json','--pack-destination',temporary],{cwd:resolve(generated),encoding:'utf8'}))[0];
  for (const expected of ['index.js','index.d.ts','react.js','react.d.ts','metadata/catalog.json','locales/en.json']) {
    if (!pack.files.some(file => file.path === expected)) throw new Error(`Missing npm asset ${expected}`);
  }
  const manifest = JSON.parse(await readFile(new URL('./package.json',import.meta.url),'utf8'));
  const packageName = JSON.parse(await readFile(join(resolve(generated),'package.json'),'utf8')).name;
  await writeFile(join(temporary,'package.json'),JSON.stringify({...manifest,scripts:{},dependencies:{...manifest.dependencies,[packageName]:`file:./${pack.filename}`}}));
  run('npm',['install','--ignore-scripts','--no-audit','--no-fund']);
  const rootless=join(temporary,'rootless');
  await mkdir(rootless);
  await writeFile(join(rootless,'package.json'),JSON.stringify({private:true,type:'module',dependencies:{i18next:'25.6.3',[packageName]:`file:../${pack.filename}`}}));
  run('npm',['install','--ignore-scripts','--omit=optional','--no-audit','--no-fund'],rootless);
  let hasReact=false;try { await access(join(rootless,'node_modules/react')); hasReact=true; } catch {}
  if(hasReact) throw new Error('Root import fixture unexpectedly installed React');
  run('node',['--input-type=module','-e',`import {literal} from ${JSON.stringify(packageName)}; if(literal('root').text !== 'root') throw Error('Root import failed');`],rootless);

  await writeFile(join(temporary,'contracts.ts'),`
import {messages, literal, resolveText, type UiText} from ${JSON.stringify(packageName)};
import {useKtstrings} from ${JSON.stringify(packageName+'/react')};
const heading: UiText = messages.welcome({name:'Ada'});
messages.itemsCount({count:3});
// @ts-expect-error Missing name
messages.welcome({});
// @ts-expect-error Wrong integer argument
messages.itemsCount({count:'3'});
// @ts-expect-error Extra constructor argument
messages.welcome({name:'Ada',lng:'ar'});
declare const i18n: Parameters<typeof resolveText>[0];
const preferences: readonly string[] = ['ja','fr'];
resolveText(i18n,heading); resolveText(i18n,heading,'fr'); resolveText(i18n,heading,preferences);
// @ts-expect-error Preferences are strings
resolveText(i18n,heading,[1]);
function Component() { useKtstrings(); useKtstrings('fr'); useKtstrings(preferences); }
literal(''); heading; Component;
`);
  run(join(temporary,'node_modules/.bin/tsc'),['--noEmit','--strict','--skipLibCheck','--module','NodeNext','--moduleResolution','NodeNext','--target','ES2022','contracts.ts']);
  const fixture = await readFile(new URL('./runtime-fixture.mjs',import.meta.url),'utf8');
  await writeFile(join(temporary,'runtime.mjs'),fixture.replaceAll('__PACKAGE__',packageName));
  run('node',['runtime.mjs']);
  // The generated matcher against the conformance table that the Kotlin, C++ and C# tests use.
  const installed = await readFile(join(temporary,'node_modules',packageName,'index.js'),'utf8');
  const matcher = installed.split('// locale-matching:start')[1]?.split('// locale-matching:end')[0];
  if (!matcher) throw new Error('Generated package has no locale matching block');
  const selectFrom = new Function(`${matcher}\nreturn selectFrom;`)();
  const table = JSON.parse(await readFile(new URL('../shared/locale-matching.json',import.meta.url),'utf8')).cases;
  if (table.length < 500) throw new Error('Locale matching table is incomplete');
  for (const c of table) {
    const actual = selectFrom(c.preferences,c.available,c.source);
    if (actual !== c.expected) throw new Error(`Locale matching differs for ${JSON.stringify(c)}: got ${actual}`);
  }
  console.log(`React matched ${table.length} rows of integration/shared/locale-matching.json`);
  const sharedCases = fileURLToPath(new URL('../shared/cases.json',import.meta.url));
  const sharedFixture = await readFile(new URL('./shared-cases-fixture.mjs',import.meta.url),'utf8');
  await writeFile(join(temporary,'shared-cases.mjs'),sharedFixture.replaceAll('__PACKAGE__',packageName));
  run('node',['shared-cases.mjs',sharedCases]);
  await writeFile(join(temporary,'index.html'),'<div id="root"></div><script type="module" src="/entry.js"></script>');
  await writeFile(join(temporary,'entry.js'),`import React from 'react'; import {createRoot} from 'react-dom/client'; import {I18nextProvider} from 'react-i18next'; import {createInstance} from 'i18next'; import {registerKtstrings,messages} from '${packageName}'; import {useKtstrings} from '${packageName}/react'; const i18n=createInstance(); registerKtstrings(i18n); await i18n.init({lng:'en',initImmediate:false}); function App(){ const {text}=useKtstrings(); return React.createElement('p',null,text(messages.welcome({name:'Ada'}))); } createRoot(document.getElementById('root')).render(React.createElement(I18nextProvider,{i18n},React.createElement(App)));`);
  run(join(temporary,'node_modules/.bin/esbuild'),['entry.js','--bundle','--minify','--format=esm','--target=es2022','--outdir=dist']);
  console.log('Installed npm tarball, typing, native i18next semantics, SSR/hydration, language switching and production bundle passed.');
} finally { if (!process.env.KTSTRINGS_KEEP_FIXTURE) await rm(temporary,{recursive:true,force:true}); else console.log(temporary); }
