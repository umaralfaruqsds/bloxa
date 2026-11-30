// Validates every shared contract schema and every fixture in shared/contracts/fixtures/index.json.
// Usage: cd scripts/contracts && npm ci && npm run validate
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join, relative, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import Ajv2020 from 'ajv/dist/2020.js';
import addFormats from 'ajv-formats';

const contracts = join(dirname(fileURLToPath(import.meta.url)), '..', '..', 'shared', 'contracts');
const ajv = new Ajv2020({ strict: true, allErrors: true, allowUnionTypes: true });
addFormats(ajv);

function walk(dir) {
  return readdirSync(dir).flatMap((n) => {
    const p = join(dir, n);
    return statSync(p).isDirectory() ? walk(p) : [p];
  });
}

let failures = 0;
const schemaFiles = walk(contracts).filter((p) => p.endsWith('.schema.json'));
for (const f of schemaFiles) ajv.addSchema(JSON.parse(readFileSync(f, 'utf8')));
for (const f of schemaFiles) {
  const id = JSON.parse(readFileSync(f, 'utf8')).$id;
  try { ajv.getSchema(id); } catch (e) { failures++; console.error(`SCHEMA ${relative(contracts, f)}: ${e.message}`); }
}
console.log(`compiled ${schemaFiles.length} schemas`);

const index = JSON.parse(readFileSync(join(contracts, 'fixtures', 'index.json'), 'utf8'));
for (const m of index.models) {
  const validate = ajv.getSchema(`https://bloxa.dev/contracts/${m.schema}`);
  const data = JSON.parse(readFileSync(join(contracts, 'fixtures', m.file), 'utf8'));
  const items = m.array ? data : [data];
  if (m.array && !Array.isArray(data)) { failures++; console.error(`FIXTURE ${m.file}: expected an array`); continue; }
  items.forEach((item, i) => {
    if (!validate(item)) {
      failures++;
      console.error(`FIXTURE ${m.file}[${i}] vs ${m.schema}:`, ajv.errorsText(validate.errors));
    }
  });
  console.log(`ok  ${m.file} (${items.length})`);
}

// Error fixtures: every expected value must be a valid BloxaError and use the default-message table consistently.
const errSchema = ajv.getSchema('https://bloxa.dev/contracts/common/error.schema.json');
const codes = JSON.parse(readFileSync(join(contracts, 'common', 'error-codes.json'), 'utf8'));
const cases = JSON.parse(readFileSync(join(contracts, 'fixtures', 'errors', 'error_cases.json'), 'utf8')).cases;
for (const c of cases) {
  if (!errSchema(c.expected)) { failures++; console.error(`ERROR CASE "${c.name}":`, ajv.errorsText(errSchema.errors)); }
}
const enumCodes = new Set(errSchema.schema.$defs.code.enum);
for (const code of Object.keys(codes.default_messages)) {
  if (!enumCodes.has(code)) { failures++; console.error(`default_messages has unknown code ${code}`); }
}
for (const code of enumCodes) {
  if (!codes.default_messages[code]) { failures++; console.error(`missing default message for ${code}`); }
}
for (const v of [...Object.values(codes.postgrest_codes), ...Object.values(codes.auth_codes), ...Object.values(codes.http_status)]) {
  if (!enumCodes.has(v)) { failures++; console.error(`mapping targets unknown code ${v}`); }
}
console.log(`ok  errors/error_cases.json (${cases.length})`);

if (failures) { console.error(`\n${failures} contract failure(s)`); process.exit(1); }
console.log('\nall contracts valid');
