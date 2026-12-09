// Uso: node tools/render-preview/render-v2.js <datos.json> <dir-salida> [ancho] [alto]
// Renderiza con Chromium headless (WebGL2 sobre SwiftShader) los frames exportados por
// ProjectHarnessExportTest usando los shaders v2 reales de la app.
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');

(async () => {
  const [dataPath, outDir, w = '540', h = '960'] = process.argv.slice(2);
  const shaderDir = path.join(__dirname, '../../app/src/main/assets/shaders/v2');
  const shaders = {};
  for (const f of fs.readdirSync(shaderDir)) shaders[f] = fs.readFileSync(path.join(shaderDir, f), 'utf8');
  const data = JSON.parse(fs.readFileSync(dataPath, 'utf8'));
  fs.mkdirSync(outDir, { recursive: true });
  const browser = await chromium.launch({ args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'] });
  const page = await browser.newPage();
  page.on('pageerror', (e) => { console.error('Error en página:', e.message); process.exitCode = 1; });
  page.on('console', (m) => { if (m.type() === 'error') console.error(m.text()); });
  await page.setContent('<html><body style="margin:0;background:#000"></body></html>');
  if (process.env.V2_DEBUG) await page.evaluate(() => { window.V2_DEBUG = true; });
  await page.addScriptTag({ content: fs.readFileSync(path.join(__dirname, 'harness-v2.js'), 'utf8') });
  const n = await page.evaluate(([s, d, W, H]) => window.setupV2(s, d, W, H), [shaders, data, +w, +h]);
  for (let i = 0; i < n; i++) {
    const t0 = Date.now();
    const url = await page.evaluate((fi) => window.renderV2(fi), i);
    const name = `${data.project.id}_${String(data.frames[i].frame).padStart(4, '0')}.png`;
    fs.writeFileSync(path.join(outDir, name), Buffer.from(url.split(',')[1], 'base64'));
    console.log(`${name} (${Date.now() - t0} ms)`);
  }
  await browser.close();
})().catch((e) => { console.error(e); process.exit(1); });
