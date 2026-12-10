// OpenPulse Discord bot: posts new releases into the OpenPulse Discord server.
// Runs in GitHub Actions (.github/workflows/discord.yml) – no PC needed.
//
//   #updates        every new version, with download buttons
//   #ankündigungen  big versions (x.y.0)
//
// Every post carries a marker in the embed footer; before posting the bot reads the channel's
// last messages, so nothing is posted twice and no state file is needed.
//
//   DISCORD_BOT_TOKEN=…  node scripts/discord-bot.mjs      post
//   node scripts/discord-bot.mjs --dry                       only show what would be posted

const REPO = 'AlphaMiro9/OpenPulse';
const COLOR = 0x7c5cff;
const ICON = 'https://raw.githubusercontent.com/AlphaMiro9/OpenPulse/main/asset/openpulse-icon.png';
// Tolerate copy & paste leftovers: spaces, quotes, a leading "Bot ".
const TOKEN = (process.env.DISCORD_BOT_TOKEN || '').trim().replace(/^["']|["']$/g, '').replace(/^Bot\s+/i, '').trim();
const DRY = process.argv.includes('--dry') || !TOKEN;
const log = (...a) => console.log(...a);

// ── Discord REST ──
async function api(method, path, body) {
  for (let i = 0; i < 4; i++) {
    const r = await fetch('https://discord.com/api/v10' + path, {
      method,
      headers: { Authorization: 'Bot ' + TOKEN, 'Content-Type': 'application/json', 'User-Agent': `OpenPulseBot (https://github.com/${REPO}, 1.0)` },
      body: body ? JSON.stringify(body) : undefined,
    });
    if (r.status === 429) { const wait = ((await r.json()).retry_after || 1) * 1000 + 200; await new Promise(res => setTimeout(res, wait)); continue; }
    if (r.status === 401) throw new Error(`Discord lehnt das Token ab (401) – Länge ${TOKEN.length}, ${TOKEN.split('.').length} Teil(e). Gebraucht wird Bot → „Token zurücksetzen“ → Kopieren.`);
    if (!r.ok) throw new Error(`Discord ${method} ${path}: ${r.status} ${await r.text()}`);
    return r.status === 204 ? null : r.json();
  }
  throw new Error('Discord: zu viele Anfragen');
}

// ── GitHub ──
async function gh(path) {
  const headers = { 'User-Agent': 'OpenPulseBot', Accept: 'application/vnd.github+json' };
  if (process.env.GITHUB_TOKEN) headers.Authorization = 'Bearer ' + process.env.GITHUB_TOKEN;
  const r = await fetch('https://api.github.com/repos/' + REPO + path, { headers });
  if (!r.ok) throw new Error(`GitHub ${path}: ${r.status}`);
  return r.json();
}

let me = null, channels = [], pingRole = null; // pingRole: members who chose 🔔 Update-Ping
function channel(name) {
  const ch = channels.find(c => c.name === name && (c.type === 0 || c.type === 5));
  if (!ch && !DRY) log(`⚠ Kanal #${name} nicht gefunden`);
  return ch || (DRY ? { id: name, name } : null);
}
const footerOf = (m) => (m.embeds || []).map(e => (e.footer && e.footer.text) || '').join(' ');
async function post(name, key, msg) {
  const ch = channel(name);
  if (!ch) return;
  if (!DRY) {
    const recent = await api('GET', `/channels/${ch.id}/messages?limit=50`);
    if (recent.some(m => m.author && m.author.id === me && footerOf(m).includes(key))) { log(`= #${name}: „${key}“ schon da`); return; }
  }
  for (const e of msg.embeds || []) e.footer = { text: `OpenPulse · ${key}`, icon_url: ICON };
  if (DRY) { log(`\n→ #${name} [${key}]\n` + JSON.stringify(msg, null, 1)); return; }
  const sent = await api('POST', `/channels/${ch.id}/messages`, { allowed_mentions: { parse: [] }, ...msg });
  // Announcement channels: publish, so servers following the channel get it too.
  if (ch.type === 5) await api('POST', `/channels/${ch.id}/messages/${sent.id}/crosspost`).catch(() => {});
  log(`✓ #${name}: ${key}`);
}

// ── release text: the release body, otherwise the commit titles since the previous version ──
async function notes(rel, previous) {
  const body = (rel.body || '').replace(/\r/g, '').replace(/\*\*Full Changelog\*\*.*$/ms, '').trim();
  if (body) return body.slice(0, 3500);
  if (!previous) return 'Die erste Version von OpenPulse – Musik und Videos ohne Werbung.';
  try {
    const cmp = await gh(`/compare/${previous.tag_name}...${rel.tag_name}`);
    const titles = [...new Set(cmp.commits.map(c => c.commit.message.split('\n')[0]))]
      .filter(t => !/^OpenPulse \d/.test(t) && !/^Merge /.test(t));
    return titles.length ? titles.slice(-15).map(t => '• ' + t).join('\n') : 'Fehlerbehebungen und Verbesserungen.';
  } catch { return 'Fehlerbehebungen und Verbesserungen.'; }
}

function downloads(rel) {
  const pick = (re) => (rel.assets || []).find(a => re.test(a.name));
  const links = [
    ['Android', pick(/android-universal\.apk$/)],
    ['Windows', pick(/^OpenPulse-[\d.]+\.msi$/)],
    ['Windows ARM', pick(/arm64\.msi$/)],
    ['macOS', pick(/\.dmg$/)],
  ].filter(([, a]) => a);
  const buttons = links.map(([label, a]) => ({ type: 2, style: 5, label, url: a.browser_download_url }));
  buttons.push({ type: 2, style: 5, label: 'Alle Dateien', url: rel.html_url });
  return [{ type: 1, components: buttons.slice(0, 5) }];
}

async function releases() {
  const list = (await gh('/releases?per_page=10')).filter(r => !r.draft && !r.prerelease);
  // Only releases that carry their files (the release job uploads them all at once).
  const ready = list.filter(r => (r.assets || []).some(a => a.name.endsWith('.apk')));
  for (const rel of ready.slice(0, 1)) { // only the newest version
    const version = rel.tag_name.replace(/^v/, '');
    const previous = list[list.indexOf(rel) + 1];
    const text = await notes(rel, previous);
    const embed = {
      title: `OpenPulse ${version} ist da`,
      url: rel.html_url,
      description: text + '\n\nUnten herunterladen und einfach über die alte Version installieren.',
      color: COLOR,
      thumbnail: { url: ICON },
      timestamp: rel.published_at,
    };
    const ping = pingRole ? { content: `<@&${pingRole}>`, allowed_mentions: { roles: [pingRole] } } : {};
    await post('updates', `v${version}`, { ...ping, embeds: [embed], components: downloads(rel) });
    if (/^\d+\.\d+\.0$/.test(version)) {
      await post('ankündigungen', `big-v${version}`, {
        embeds: [{ ...embed, title: `🎉 OpenPulse ${version}`, description: text }],
        components: downloads(rel),
      });
    }
  }
}

// ── main ──
if (!DRY) {
  me = (await api('GET', '/users/@me')).id;
  const guilds = await api('GET', '/users/@me/guilds');
  const guild = guilds.find(g => /openpulse/i.test(g.name)) || guilds[0];
  if (!guild) throw new Error('Der Bot ist auf keinem Server – erst über den Einladungslink hinzufügen.');
  channels = await api('GET', `/guilds/${guild.id}/channels`);
  pingRole = ((await api('GET', `/guilds/${guild.id}/roles`)).find(r => r.name.includes('Update-Ping')) || {}).id || null;
  log(`Server: ${guild.name}`);
} else {
  log('Probelauf (kein Token oder --dry): es wird nichts gesendet.');
}
await releases();
