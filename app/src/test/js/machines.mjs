// Loads the pure state machines out of the adapter's content.js (between the "machine: …"
// markers) without its page code, so node can test them. content.js stays one file, as the
// adapter update ships it.
import { readFileSync } from "node:fs";

const source = readFileSync(new URL("../../main/assets/extensions/veneer/content.js", import.meta.url), "utf8");

export function machine(name) {
  const begin = `// --- machine: ${name.toLowerCase()} (begin)`;
  const end = `// --- machine: ${name.toLowerCase()} (end)`;
  const from = source.indexOf(begin);
  const to = source.indexOf(end);
  if (from < 0 || to < from) throw new Error(`no machine "${name}" in content.js`);
  return new Function(`"use strict";\n${source.slice(from, to)}\nreturn ${name};`)();
}
