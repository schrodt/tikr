// Erzeugt die Feature-Grafik (1024 × 500) für Google Play in fastlane/metadata/android/<sprache>/images/.
// Aufruf aus dem Repository-Wurzelverzeichnis: node docs/tools/make-feature-graphic.js
// Braucht Playwright mit Chromium.
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');

const root = path.resolve(__dirname, '../..');
const logo = fs.readFileSync(path.join(root, 'docs/brand/tikr-lockup-on-dark.svg'), 'utf8');
const texts = {
  'de-DE': ['Zeiterfassung, die deine Daten', 'dorthin bringt, wo du sie brauchst.', 'Offline · Nextcloud · TMetric · Webhooks'],
  'en-US': ['Time tracking that takes your data', 'wherever you need it.', 'Offline · Nextcloud · TMetric · Webhooks'],
};

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1024, height: 500 }, deviceScaleFactor: 1 });
  for (const [lang, [a, b, c]] of Object.entries(texts)) {
    await page.setContent(`<!DOCTYPE html><html><head><style>
      html,body{margin:0;width:1024px;height:500px;background:#0A0A0A;font-family:Inter,'DejaVu Sans',sans-serif;color:#fff;overflow:hidden}
      .wrap{position:absolute;left:80px;top:0;bottom:0;display:flex;flex-direction:column;justify-content:center}
      .logo svg{width:300px;height:120px}
      h1{font-size:38px;font-weight:600;line-height:1.25;margin:28px 0 22px;letter-spacing:-0.3px}
      p{font-size:22px;margin:0;color:#5FFF00;font-weight:500}
      .ring{position:absolute;right:-120px;top:-60px;width:560px;height:560px;border-radius:50%;border:28px solid #1C1C1C}
      .ring2{position:absolute;right:20px;top:80px;width:280px;height:280px;border-radius:50%;border:20px solid #5FFF00;opacity:.12}
    </style></head><body><div class="ring"></div><div class="ring2"></div>
      <div class="wrap"><div class="logo">${logo}</div><h1>${a}<br>${b}</h1><p>${c}</p></div></body></html>`);
    const out = path.join(root, `fastlane/metadata/android/${lang}/images/featureGraphic.png`);
    fs.mkdirSync(path.dirname(out), { recursive: true });
    await page.screenshot({ path: out });
    console.log(out);
  }
  await browser.close();
})();
