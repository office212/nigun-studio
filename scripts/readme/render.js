// Renders the README artwork (docs/readme/*.png) from the app's own screenshots, palette and fonts.
// Run from the repository root:  node scripts/readme/render.js
// Needs Playwright with Chromium (require('playwright')). Re-run after the screenshots change.
const { chromium } = require('playwright');
const path = require('path');
const fs = require('fs');

const ROOT = path.resolve(__dirname, '../..');
const OUT = path.join(ROOT, 'docs/readme');
const SHOTS = path.join(ROOT, 'docs/screenshots');
const FONT = path.join(ROOT, 'app/src/main/res/font');
fs.mkdirSync(OUT, { recursive: true });

// The app's dark palette (ui/theme/Palette.kt)
const C = {
  bg: '#0E0F11', surface: '#16181B', surface2: '#1D2024', surface3: '#262A2F', outline: '#3A4048',
  text: '#EDE8E0', text2: '#B3ADA3', text3: '#8E8880',
  brass: '#E8A33D', copper: '#D9824B', sage: '#6FC98F', rust: '#C7684F', teal: '#4FB3A9', rose: '#D97C8A',
};

const img = (p) => 'file://' + path.join(SHOTS, p);

// 8-point star lattice (the qanun rosette drawn in the app), as a tiling SVG background
const starTile = (stroke, op) => {
  const s = `<svg xmlns='http://www.w3.org/2000/svg' width='120' height='120' viewBox='0 0 120 120'>
    <g fill='none' stroke='${stroke}' stroke-opacity='${op}' stroke-width='1'>
      <rect x='35' y='35' width='50' height='50'/>
      <rect x='35' y='35' width='50' height='50' transform='rotate(45 60 60)'/>
      <circle cx='60' cy='60' r='12'/>
      <path d='M0 0 L35 35 M120 0 L85 35 M0 120 L35 85 M120 120 L85 85'/>
    </g></svg>`;
  return `url("data:image/svg+xml;utf8,${encodeURIComponent(s)}")`;
};

const base = (w, h, body, extraCss = '') => `<!doctype html><html><head><meta charset="utf-8"><style>
@font-face { font-family: 'Frank'; src: url('file://${FONT}/frank_ruhl_libre.ttf'); }
@font-face { font-family: 'Heebo'; src: url('file://${FONT}/heebo.ttf'); }
* { box-sizing: border-box; margin: 0; padding: 0; }
html, body { width: ${w}px; height: ${h}px; background: ${C.bg}; color: ${C.text}; font-family: 'Heebo', sans-serif; overflow: hidden; }
.pattern { position: absolute; inset: 0; background-image: ${starTile(C.brass, 0.07)}; background-size: 120px 120px; }
.glow { position: absolute; border-radius: 50%; filter: blur(80px); }
.phone { position: absolute; background: #050506; border-radius: 34px; padding: 12px;
  box-shadow: 0 30px 80px rgba(0,0,0,.65), 0 0 0 1.5px #2b2f35, inset 0 0 0 1px #000; }
.phone img { display: block; width: 100%; height: 100%; object-fit: cover; object-position: top; border-radius: 24px; }
.phone.land { border-radius: 30px; padding: 11px; }
.phone.land img { border-radius: 20px; }
.chip { display: inline-flex; align-items: center; gap: 8px; padding: 8px 14px; border-radius: 999px;
  background: ${C.surface2}; border: 1px solid ${C.outline}; color: ${C.text}; font-size: 17px; font-weight: 500; white-space: nowrap; }
.chip b { color: ${C.brass}; font-weight: 700; }
.acc { font-family: 'DejaVu Sans', sans-serif; font-weight: 700; }
${extraCss}
</style></head><body>${body}</body></html>`;

function hero() {
  const w = 1600, h = 760;
  const body = `
  <div class="pattern"></div>
  <div class="glow" style="width:900px;height:700px;right:-200px;top:-260px;background:radial-gradient(circle, rgba(232,163,61,.38), rgba(232,163,61,0) 70%)"></div>
  <div class="glow" style="width:700px;height:600px;left:-260px;bottom:-320px;background:radial-gradient(circle, rgba(79,179,169,.20), rgba(79,179,169,0) 70%)"></div>
  <svg style="position:absolute;left:0;top:0" width="${w}" height="${h}">
    <defs><linearGradient id="g" x1="0" x2="1"><stop offset="0" stop-color="${C.brass}" stop-opacity="0"/><stop offset=".35" stop-color="${C.brass}" stop-opacity=".55"/><stop offset="1" stop-color="${C.copper}" stop-opacity="0"/></linearGradient></defs>
    <path d="M0 735 C 180 715, 300 690, 420 705 S 620 745, 760 720 S 960 670, 1100 690 S 1340 740, 1600 700" fill="none" stroke="url(#g)" stroke-width="2.5"/>
    <path d="M0 752 C 200 738, 320 712, 440 724 S 640 758, 780 740 S 980 694, 1120 708 S 1360 752, 1600 722" fill="none" stroke="url(#g)" stroke-width="1.2" opacity=".6"/>
  </svg>
  <div style="position:absolute;left:84px;top:86px;width:720px">
    <div style="font-size:17px;letter-spacing:.32em;color:${C.brass};font-weight:600">ANDROID · OPEN SOURCE · MIT</div>
    <div style="font-family:Frank;font-size:118px;line-height:1.02;margin-top:20px;font-weight:700;letter-spacing:-.01em">Nigun<br>Studio</div>
    <div style="font-family:Frank;font-size:46px;color:${C.brass};margin-top:12px;direction:rtl;text-align:left">ניגון סטודיו</div>
    <div style="font-size:26px;line-height:1.45;color:${C.text};margin-top:30px;max-width:640px">An oriental keyboard, a full studio and an accompanist that listens, in one phone.</div>
    <div style="font-size:23px;line-height:1.5;color:${C.text2};margin-top:10px;direction:rtl;text-align:left;max-width:640px">קלידים מזרחיים, אולפן שלם ומלווה שמקשיב, בטלפון אחד.</div>
    <div style="display:flex;flex-wrap:nowrap;gap:10px;margin-top:34px">
      <span class="chip"><b class="acc">½♭ ½♯</b> quarter tones</span>
      <span class="chip"><b>30</b> maqamat</span>
      <span class="chip"><b>Hum</b> → song</span>
      <span class="chip"><b>Live</b> wedding mode</span>
    </div>
  </div>
  <div class="phone" style="width:292px;height:618px;left:880px;top:70px;transform:rotate(-7deg)"><img src="${img('hum/02-rast-detected.png')}"></div>
  <div class="phone land" style="width:700px;height:338px;left:860px;top:360px;transform:rotate(3deg)"><img src="${img('live/s25-he-land-live-rast.png')}"></div>
  `;
  return { name: 'hero', w, h, html: base(w, h, body) };
}

function numbers() {
  const items = [
    ['202', 'sounds', 'צלילים · 42 כלים'],
    ['37', 'band styles', 'סגנונות ליווי'],
    ['272', 'rhythms', 'מקצבים · إيقاعات'],
    ['30', 'maqamat', 'מקאמים · مقامات'],
    ['0 ms', 'silence between songs', 'שקט בין שירים'],
    ['400', 'tests, 0 failing', 'בדיקות · 0 כשלונות'],
  ];
  const w = 1600, h = 262;
  const cards = items.map(([n, en, he], i) => `
    <div style="flex:1;background:linear-gradient(180deg, ${C.surface2}, ${C.surface});border:1px solid ${C.outline};border-radius:18px;padding:26px 20px 22px;position:relative;overflow:hidden">
      <div style="position:absolute;left:0;top:0;width:100%;height:3px;background:${[C.brass, C.copper, C.sage, C.teal, C.rose, C.brass][i]}"></div>
      <div style="font-family:Frank;font-size:62px;line-height:1;color:${C.brass};font-weight:700">${n}</div>
      <div style="font-size:19px;margin-top:14px;font-weight:600;white-space:nowrap">${en}</div>
      <div style="font-size:17px;margin-top:6px;color:${C.text2};direction:rtl;text-align:left;white-space:nowrap">${he}</div>
    </div>`).join('');
  const body = `<div class="pattern" style="opacity:.6"></div><div style="position:absolute;inset:34px 40px;display:flex;gap:18px">${cards}</div>`;
  return { name: 'numbers', w, h, html: base(w, h, body) };
}

// A row of phones with a caption under each
function showcase(name, title, heTitle, accent, phones) {
  const w = 1600;
  const land = phones.some((p) => p.land);
  const h = land ? 670 : 1050;
  const pw = 330, ph = Math.round(pw * 2.17);
  const items = phones.map((p) => {
    const W = p.land ? 690 : pw, H = p.land ? Math.round(690 * 0.462) : ph;
    return `<div style="display:flex;flex-direction:column;align-items:center;gap:22px">
      <div class="phone ${p.land ? 'land' : ''}" style="position:relative;width:${W}px;height:${H}px"><img src="${img(p.src)}"></div>
      <div style="text-align:center;max-width:${W}px">
        <div style="font-size:22px;font-weight:600">${p.en}</div>
        <div style="font-size:19px;color:${C.text2};margin-top:4px;direction:rtl">${p.he}</div>
      </div></div>`;
  }).join('');
  const body = `
  <div class="pattern" style="opacity:.8"></div>
  <div class="glow" style="width:900px;height:500px;left:350px;top:-300px;background:radial-gradient(circle, ${accent}55, ${accent}00 70%)"></div>
  <div style="position:absolute;top:44px;left:0;right:0;text-align:center">
    <div style="font-family:Frank;font-size:46px;font-weight:700">${title}</div>
    <div style="font-family:Frank;font-size:30px;color:${accent};margin-top:4px;direction:rtl">${heTitle}</div>
  </div>
  <div style="position:absolute;top:${land ? 200 : 190}px;left:0;right:0;display:flex;justify-content:center;align-items:flex-start;gap:${land ? 50 : 70}px">${items}</div>`;
  return { name, w, h, html: base(w, h, body) };
}

const pages = [
  hero(),
  numbers(),
  showcase('hum', 'Hum a nigun, get a song', 'זמזם ניגון, קבל שיר', C.brass, [
    { src: 'hum/01-start.png', en: '1 · Hum or open a recording', he: 'זמזם או פתח הקלטה' },
    { src: 'hum/02-rast-detected.png', en: '2 · Notes, quarter tones, maqam', he: 'תווים, רבעי טונים, מקאם' },
    { src: 'hum/03-rast-built.png', en: '3 · A song with a band', he: 'שיר עם להקה' },
  ]),
  showcase('live', 'Live wedding mode', 'מצב חתונה חי', C.copper, [
    { src: 'live/s25-he-land-live-rast.png', land: true, en: 'One stage screen, 8 memories per song', he: 'מסך במה אחד, 8 זיכרונות לשיר' },
    { src: 'live/s25-he-land-setlist.png', land: true, en: 'Setlist, songs flow with no silence', he: 'רשימת שירים, בלי שקט בין שירים' },
  ]),
  showcase('listen', 'An accompanist that listens', 'מלווה שמקשיב', C.sage, [
    { src: 'listen/01-card-bayati-he.png', land: true, en: 'Hears the maqam and tempo as you play', he: 'שומע מקאם וקצב תוך כדי נגינה' },
    { src: 'listen/02-band-started-he.png', land: true, en: 'and brings in the band', he: 'ומכניס את הלהקה' },
  ]),
  showcase('sampler', 'Any sound becomes an instrument', 'כל צליל הופך לכלי', C.teal, [
    { src: 'sampler/he-5-free-take.png', en: 'Record a take', he: 'הקלט' },
    { src: 'sampler/he-6-result.png', en: 'Sliced, tuned, layered', he: 'חותך, מכוון, שכבות' },
    { src: 'sampler/he-9-play.png', en: 'Play it, with quarter tones', he: 'נגן, עם רבעי טונים' },
  ]),
  showcase('composer', 'A composer that knows the tradition', 'מלחין שמכיר את המסורת', C.rose, [
    { src: 'composer/he-1-taqsim.png', en: 'Taqsim path and return', he: 'מסלול טקסים וחזרה' },
    { src: 'composer/he-4-freylekhs.png', en: "Longa, sama'i, freylekhs", he: 'לונגה, סמאעי, פריילעכס' },
    { src: 'composer/he-5-continue-sheet.png', en: 'Continue my phrase', he: 'המשך את המשפט שלי' },
  ]),
  showcase('studio', 'A finished studio', 'אולפן גמור', C.brass, [
    { src: 'studio/21-audio-clip-vocal-tools.png', en: 'Vocal correction in the maqam', he: 'תיקון קול במקאם' },
    { src: 'studio/30-arrange-automation-lane.png', en: 'Arrange with automation', he: 'עיבוד ואוטומציה' },
    { src: 'studio/40-mix-master-button.png', en: 'One-tap mastering', he: 'מאסטרינג בנגיעה' },
  ]),
];

(async () => {
  const browser = await chromium.launch();
  for (const p of pages) {
    const page = await browser.newPage({ viewport: { width: p.w, height: p.h }, deviceScaleFactor: 1.5 });
    const f = path.join(OUT, `_${p.name}.html`);
    fs.writeFileSync(f, p.html);
    await page.goto('file://' + f);
    await page.evaluate(() => document.fonts.ready);
    await page.waitForTimeout(300);
    await page.screenshot({ path: path.join(OUT, `${p.name}.png`) });
    fs.unlinkSync(f);
    await page.close();
    console.log('rendered', p.name);
  }
  await browser.close();
})();
