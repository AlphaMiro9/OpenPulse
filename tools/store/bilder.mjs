// Store pictures (Zapstore and others) from plain phone screenshots.
//   node tools/store/bilder.mjs <folder with 1.png … n.png> [language]
// Writes fastlane/metadata/android/<language>/images/phoneScreenshots. Needs Edge or Chrome (BROWSER).
import { execFile } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { promisify } from 'node:util';

const TEXTS = {
  'en-US': [
    ['Music and videos.', 'One app.', 'No ads. No account. No tracking.'],
    ['Your music,', 'in full color', 'A player that follows the cover'],
    ['Sing along', 'to every line', 'Synced lyrics with translation'],
    ['Videos,', 'minus the ads', 'Subscribe to channels, no account needed'],
    ['Your library,', 'your way', 'Playlists, artists, favorites and downloads'],
    ['See what', 'the world plays', 'Trending songs by country, every week'],
    ['Tune it', 'to your ears', '10-band equalizer, crossfade and 8D audio'],
    ['A mood', 'for every moment', 'Find music by feeling, genre or name'],
  ],
};
const WIDTH = 1440;
const HEIGHT = 3120;
const MAX_BYTES = 500_000;
const root = resolve(import.meta.dirname, '../..');
const [source, language = 'en-US'] = process.argv.slice(2);
const browser = process.env.BROWSER || ['C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', '/usr/bin/google-chrome', '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'].find(existsSync);
const url = (path) => pathToFileURL(resolve(root, path)).href;
const shots = TEXTS[language].map((text, i) => ({ text, file: resolve(source, `${i + 1}.png`) })).filter(({ file }) => existsSync(file));

/** One ribbon in the colors of the logo runs through all pictures, each shows its own piece of it. */
function ribbon(place) {
  const total = shots.length * WIDTH;
  const middle = (x) => 1420 + 520 * Math.sin((x / WIDTH) * 2.1 + 0.6);
  const half = (x) => 90 + 80 * Math.sin((x / WIDTH) * 1.3 + 1);
  const steps = Array.from({ length: shots.length * 24 + 3 }, (_, i) => (i - 1) * (WIDTH / 24));
  const edge = (points, side) => points.map((x) => `${x},${(middle(x) + side * half(x)).toFixed(1)}`).join(' L');
  const path = `M${edge(steps, -1)} L${edge([...steps].reverse(), 1)}Z`;
  const paint = `<linearGradient id="g" gradientUnits="userSpaceOnUse" x1="0" x2="${total}"><stop stop-color="#ff1230"/><stop offset=".45" stop-color="#d4008f"/><stop offset="1" stop-color="#6a10ff"/></linearGradient>`;
  return `<svg viewBox="${place * WIDTH} 0 ${WIDTH} ${HEIGHT}">${paint}<path class="glow" d="${path}" fill="url(#g)"/><path d="${path}" fill="url(#g)"/></svg>`;
}

const page = ({ text: [first, second, small], file }, place) => `<!doctype html><meta charset="utf-8"><style>
@font-face { font-family: P; font-weight: 700; src: url(${url('composeApp/src/commonMain/composeResources/font/poppins_bold.ttf')}) }
@font-face { font-family: P; font-weight: 500; src: url(${url('composeApp/src/commonMain/composeResources/font/poppins_medium.ttf')}) }
* { margin: 0; box-sizing: border-box }
body { width: ${WIDTH}px; height: ${HEIGHT}px; overflow: hidden; position: relative; background: #07060b; color: #fff; font-family: P; text-align: center }
svg { position: absolute; inset: 0; width: 100%; height: 100% }
.glow { filter: blur(150px); opacity: .75 }
header { position: absolute; inset: 170px 60px auto }
h1 { font-size: 136px; line-height: 1.12; letter-spacing: -.03em; font-weight: 700 }
p { margin-top: 34px; font-size: 54px; font-weight: 500; color: #d9d3e4 }
.phone { position: absolute; left: 50%; top: 740px; width: 1100px; transform: translateX(-50%); padding: 20px; border-radius: 132px; background: #050507;
  box-shadow: 0 0 0 5px #4a4754, 0 0 0 9px #15131b, 0 70px 160px rgba(0,0,0,.75) }
.phone img { display: block; width: 100%; border-radius: 114px }
</style>${ribbon(place)}<header><h1>${first}<br>${second}</h1><p>${small}</p></header><div class="phone"><img src="${pathToFileURL(file).href}"></div>`;

const work = mkdtempSync(join(tmpdir(), 'store-'));
const target = resolve(root, 'fastlane/metadata/android', language, 'images/phoneScreenshots');
mkdirSync(target, { recursive: true });
const open = promisify(execFile);
await Promise.all(shots.map(async (shot, place) => {
  const html = join(work, `${place + 1}.html`);
  const jpg = join(target, `${place + 1}.jpg`);
  writeFileSync(html, page(shot, place));
  // The browser chooses the format by the ending.
  await open(browser, ['--headless', '--disable-gpu', '--hide-scrollbars', '--allow-file-access-from-files', '--force-device-scale-factor=1',
    `--user-data-dir=${join(work, `profile${place}`)}`, `--window-size=${WIDTH},${HEIGHT}`, `--screenshot=${jpg}`, pathToFileURL(html).href]);
  const size = statSync(jpg).size;
  console.log(jpg, Math.round(size / 1000), 'KB', size > MAX_BYTES ? '– too large for Zapstore' : '');
}));
rmSync(work, { recursive: true, force: true, maxRetries: 5, retryDelay: 300 });
