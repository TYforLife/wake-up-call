// The "Lights out" design's screens (docs/design/lights-out.md), from the Claude Design canvas's artboards in src/, to
// PNG: node docs/design/v3/render.js <out dir> <scale, 2 for the mockups> src/F01-Land.dc.html …
// lights-out.md lists which artboard is which mockup id.
const { chromium } = require('playwright');
const path = require('path');
(async () => {
  const [outDir, scale, ...files] = process.argv.slice(2);
  const b = await chromium.launch();
  for (const f of files) {
    const p = await b.newPage({ viewport: { width: 390, height: 844 }, deviceScaleFactor: Number(scale) });
    await p.goto('file://' + path.resolve(f));
    await p.waitForTimeout(400);
    const el = await p.$('x-dc > div');
    await el.screenshot({ path: path.join(outDir, path.basename(f).replace('.dc.html', '.png')) });
    await p.close();
  }
  await b.close();
})();
