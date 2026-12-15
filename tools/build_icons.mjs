#!/usr/bin/env node
// Rasterizes the Lucide icon set used by Tidal into a committed PNG atlas folder.
// The Gradle build never needs Node: it only verifies the committed output.
import { mkdirSync, readFileSync, writeFileSync, existsSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { Resvg } from '@resvg/resvg-js';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const iconsJson = join(root, 'tools', 'icons.json');
const lucideDir = join(root, 'tools', 'node_modules', 'lucide-static', 'icons');
const outputDir = join(root, 'fabric', 'shared', 'src', 'client', 'resources',
    'assets', 'tidal', 'textures', 'gui', 'icons', 'lucide');
const SIZES = [32, 48, 64, 96];

const mapping = JSON.parse(readFileSync(iconsJson, 'utf8'));
const seen = new Map();
let failures = 0;

mkdirSync(outputDir, { recursive: true });

for (const [enumName, lucideName] of Object.entries(mapping)) {
    if (!/^[A-Z][A-Z0-9_]*$/.test(enumName)) {
        console.error(`Invalid enum name: ${enumName}`);
        failures++;
    }
    if (seen.has(lucideName)) {
        console.error(`Duplicate Lucide mapping: ${lucideName} used by ${seen.get(lucideName)} and ${enumName}`);
        failures++;
        continue;
    }
    seen.set(lucideName, enumName);
    const source = join(lucideDir, `${lucideName}.svg`);
    if (!existsSync(source)) {
        console.error(`Missing Lucide icon: ${lucideName} (for ${enumName})`);
        failures++;
        continue;
    }
    let svg = readFileSync(source, 'utf8')
        .replace(/currentColor/g, '#FFFFFF')
        .replace(/stroke-width="[^"]*"/g, 'stroke-width="1.75"');
    if (!/stroke-width=/.test(svg)) svg = svg.replace('<svg ', '<svg stroke-width="1.75" ');
    for (const size of SIZES) {
        const rendered = new Resvg(svg, { fitTo: { mode: 'width', value: size } })
            .render()
            .asPng();
        writeFileSync(join(outputDir, `${enumName.toLowerCase()}_${size}.png`), rendered);
    }
}

if (failures > 0) process.exit(1);
console.log(`Generated ${Object.keys(mapping).length} icons x ${SIZES.length} sizes in ${outputDir}`);
