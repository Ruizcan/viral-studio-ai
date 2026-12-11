// Uso: node tools/render-preview/render.js <scene.json> <dir-salida> [ancho] [alto] [cada-n-frames]
// Renderiza con Chromium headless (WebGL2 sobre SwiftShader) los frames exportados por
// PreviewDataExportTest usando los shaders reales de la app.
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');

(async () => {
  const [dataPath, outDir, w = '540', h = '960', every = '1'] = process.argv.slice(2);
  const shaderDir = path.join(__dirname, '../../app/src/main/assets/shaders');
  const shaders = {};
  for (const f of fs.readdirSync(shaderDir)) {
    if (fs.statSync(path.join(shaderDir, f)).isFile()) shaders[f] = fs.readFileSync(path.join(shaderDir, f), 'utf8');
  }
  const data = JSON.parse(fs.readFileSync(dataPath, 'utf8'));
  fs.mkdirSync(outDir, { recursive: true });
  const browser = await chromium.launch({ args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'] });
  const page = await browser.newPage();
  page.on('pageerror', (e) => { console.error('Error en página:', e.message); process.exitCode = 1; });
  await page.setContent('<html><body style="margin:0;background:#000"></body></html>');
  await page.addScriptTag({ content: fs.readFileSync(path.join(__dirname, 'harness.js'), 'utf8') });
  const n = await page.evaluate(([s, d, W, H]) => window.setupHarness(s, d, W, H), [shaders, data, +w, +h]);
  let k = 0;
  for (let i = 0; i < n; i += +every) {
    const url = await page.evaluate((fi) => window.renderFrame(fi), i);
    fs.writeFileSync(path.join(outDir, `frame_${String(k++).padStart(4, '0')}.png`), Buffer.from(url.split(',')[1], 'base64'));
  }
  console.log(`Renderizados ${k} frames en ${outDir}`);
  await browser.close();
})().catch((e) => { console.error(e); process.exit(1); });
