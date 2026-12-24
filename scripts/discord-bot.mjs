// OpenPulse Discord bot. Runs in GitHub Actions (.github/workflows/discord.yml) – no PC needed.
//
//   #updates         every new version, with download buttons (+ ping for 🔔 Update-Ping)
//   #ankündigungen   big versions (x.y.0)
//   #ankündigungen   the iPhone test version (pre-release "ios-test"), once
//   #dev-builds      every OpenPulse Dev build (pre-release "dev"), only for Tester and team
//   #fehler-melden   new posts become GitHub issues; closed issues get "✅ Behoben" and a reply
//   #ideen           the same, with "✅ Umgesetzt"
//   #allgemein       weekly summary (--weekly)
//   #server-boosts   boosts, moved out of #willkommen (Discord puts them where it greets new members)
//
// No state file: posts carry a marker in the embed footer, issues carry the Discord thread id
// in their body, and the label "discord-gemeldet" marks issues whose closing was already posted.
//
//   DISCORD_BOT_TOKEN=…  node scripts/discord-bot.mjs [--weekly]
//   node scripts/discord-bot.mjs --setup    also renew logo, channels and welcome text (after changing them)
//   node scripts/discord-bot.mjs --dry      only show what would happen (reads, never writes)

import { readFileSync } from 'node:fs';

const REPO = 'AlphaMiro9/OpenPulse';
const COLOR = 0x7c5cff;
// Address of the Cloudflare Worker with scripts/discord-befehle.mjs. Empty: slash commands are left alone.
const COMMANDS_URL = (process.env.DISCORD_COMMANDS_URL || '').trim();
const DEV_COLOR = 0x14b8a6;
// Discord keeps a picture for its address: raise the number when the logo changes.
const ICON_FILE = 'https://raw.githubusercontent.com/AlphaMiro9/OpenPulse/main/asset/openpulse-icon.png';
const ICON = ICON_FILE + '?v=2';
// Tolerate copy & paste leftovers: spaces, quotes, a leading "Bot ".
const TOKEN = (process.env.DISCORD_BOT_TOKEN || '').trim().replace(/^["']|["']$/g, '').replace(/^Bot\s+/i, '').trim();
const DRY = process.argv.includes('--dry') || !TOKEN;
const WEEKLY = process.argv.includes('--weekly');
const SETUP = process.argv.includes('--setup');
const log = (...a) => console.log(...a);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// ── Discord REST (in a dry run only GET requests go out) ──
async function api(method, path, body) {
  if (!TOKEN) throw new Error('kein Discord-Token');
  if (DRY && method !== 'GET') { log(`   (Probelauf) Discord ${method} ${path}`); return null; }
  for (let i = 0; i < 4; i++) {
    const r = await fetch('https://discord.com/api/v10' + path, {
      method,
      headers: { Authorization: 'Bot ' + TOKEN, 'Content-Type': 'application/json', 'User-Agent': `OpenPulseBot (https://github.com/${REPO}, 1.1)` },
      body: body ? JSON.stringify(body) : undefined,
    });
    if (r.status === 429) { await sleep(((await r.json()).retry_after || 1) * 1000 + 200); continue; }
    if (r.status === 401) throw new Error(`Discord lehnt das Token ab (401) – Länge ${TOKEN.length}, ${TOKEN.split('.').length} Teil(e). Gebraucht wird Bot → „Token zurücksetzen“ → Kopieren.`);
    if (!r.ok) throw new Error(`Discord ${method} ${path}: ${r.status} ${await r.text()}`);
    return r.status === 204 ? null : r.json();
  }
  throw new Error('Discord: zu viele Anfragen');
}

// ── GitHub REST (in a dry run only GET requests go out) ──
async function gh(path, method = 'GET', body) {
  if (DRY && method !== 'GET') { log(`   (Probelauf) GitHub ${method} ${path}`); return null; }
  const headers = { 'User-Agent': 'OpenPulseBot', Accept: 'application/vnd.github+json' };
  if (process.env.GITHUB_TOKEN) headers.Authorization = 'Bearer ' + process.env.GITHUB_TOKEN;
  const r = await fetch('https://api.github.com/repos/' + REPO + path, { method, headers, body: body ? JSON.stringify(body) : undefined });
  if (!r.ok) throw new Error(`GitHub ${method} ${path}: ${r.status} ${await r.text()}`);
  return r.status === 204 ? null : r.json();
}

// ── server state ──
let me = null, guild = null, channels = [], roles = [];
const roleId = (name) => (roles.find((r) => r.name === name) || {}).id || null;
function channel(name, types = [0, 5]) {
  const ch = channels.find((c) => c.name === name && types.includes(c.type));
  if (!ch && TOKEN) log(`⚠ Kanal #${name} nicht gefunden`);
  return ch || (TOKEN ? null : { id: name, name, type: 0 });
}
const footerOf = (m) => (m.embeds || []).map((e) => (e.footer && e.footer.text) || '').join(' ');
const mine = (m) => m.author && m.author.id === me;

// Posts once per key: the channel's last 50 messages are checked for the marker first.
// With [refresh], a post already there takes over a text that changed since (release notes edited later).
async function post(ch, key, msg, refresh = false) {
  if (!ch) return null;
  let recent = [];
  if (TOKEN) {
    recent = await api('GET', `/channels/${ch.id}/messages?limit=50`);
  }
  for (const e of msg.embeds || []) e.footer = { text: `OpenPulse · ${key}`, icon_url: ICON };
  const old = recent.find((m) => mine(m) && footerOf(m).split('· ').pop().trim() === key);
  if (old) {
    const text = (m) => ((m.embeds[0] || {}).description || '').trim();
    if (refresh && text(old) !== text(msg)) {
      await api('PATCH', `/channels/${ch.id}/messages/${old.id}`, { embeds: msg.embeds, allowed_mentions: { parse: [] } });
      log(`✎ #${ch.name}: „${key}“ aktualisiert`);
    } else log(`= #${ch.name}: „${key}“ schon da`);
    return null;
  }
  if (DRY) { log(`\n→ #${ch.name} [${key}]\n` + JSON.stringify(msg, null, 1)); return { recent }; }
  const sent = await api('POST', `/channels/${ch.id}/messages`, { allowed_mentions: { parse: [] }, ...msg });
  // Announcement channels: publish, so servers following the channel get it too.
  if (ch.type === 5) await api('POST', `/channels/${ch.id}/messages/${sent.id}/crosspost`).catch(() => {});
  log(`✓ #${ch.name}: ${key}`);
  return { sent, recent };
}

// Discord allows five buttons per row.
const linkButtons = (links) => {
  const rows = [];
  for (let i = 0; i < links.length; i += 5) {
    rows.push({ type: 1, components: links.slice(i, i + 5).map(([label, url]) => ({ type: 2, style: 5, label, url })) });
  }
  return rows;
};
const commitTitles = (commits) => [...new Set(commits.map((c) => c.commit.message.split('\n')[0]))]
  .filter((t) => !/^OpenPulse \d/.test(t) && !/^Merge /.test(t));

// ═══ 1. Releases → #updates / #ankündigungen ═══

async function notes(rel, previous) {
  const body = (rel.body || '').replace(/\r/g, '').replace(/\*\*Full Changelog\*\*.*$/ms, '').trim();
  if (body) return body.slice(0, 3500);
  if (!previous) return 'Die erste Version von OpenPulse – Musik und Videos ohne Werbung.';
  try {
    const titles = commitTitles((await gh(`/compare/${previous.tag_name}...${rel.tag_name}`)).commits);
    return titles.length ? titles.slice(-15).map((t) => '• ' + t).join('\n') : 'Fehlerbehebungen und Verbesserungen.';
  } catch { return 'Fehlerbehebungen und Verbesserungen.'; }
}

function downloads(rel) {
  const pick = (re) => (rel.assets || []).find((a) => re.test(a.name));
  const links = [
    ['Android', pick(/android-universal\.apk$/)],
    ['Windows', pick(/^OpenPulse-[\d.]+\.msi$/)],
    ['Windows ARM', pick(/arm64\.msi$/)],
    ['macOS', pick(/\.dmg$/)],
    ['Linux', pick(/\.AppImage$/)],
  ].filter(([, a]) => a).map(([label, a]) => [label, a.browser_download_url]);
  return linkButtons([...links, ['Alle Dateien', rel.html_url]]);
}

let stable = []; // published stable releases, newest first
async function releases() {
  // Only releases that carry their files (the release job uploads them all at once).
  const rel = stable.find((r) => (r.assets || []).some((a) => a.name.endsWith('.apk')));
  if (!rel) return;
  const version = rel.tag_name.replace(/^v/, '');
  const text = await notes(rel, stable[stable.indexOf(rel) + 1]);
  const embed = {
    title: `OpenPulse ${version} ist da`,
    url: rel.html_url,
    description: text + '\n\nUnten herunterladen und einfach über die alte Version installieren.',
    color: COLOR,
    thumbnail: { url: ICON },
    timestamp: rel.published_at,
  };
  const pingRole = roleId('🔔 Update-Ping') || roles.find((r) => r.name.includes('Update-Ping'))?.id;
  const ping = pingRole ? { content: `<@&${pingRole}>`, allowed_mentions: { roles: [pingRole] } } : {};
  await post(channel('updates'), `v${version}`, { ...ping, embeds: [embed], components: downloads(rel) }, true);
  if (/^\d+\.\d+\.0$/.test(version)) {
    await post(channel('ankündigungen'), `big-v${version}`, {
      embeds: [{ ...embed, title: `🎉 OpenPulse ${version}`, description: text }],
      components: downloads(rel),
    }, true);
  }
}

// The iPhone test version: one call for testers, as long as the pre-release "ios-test" exists.
async function iosTest() {
  const rel = await gh('/releases/tags/ios-test').catch(() => null);
  const ipa = rel && rel.assets.find((a) => a.name.endsWith('.ipa'));
  if (!ipa) return;
  const mention = (name, type) => { const ch = channel(name, [type]); return ch ? `<#${ch.id}>` : '#' + name; };
  await post(channel('ankündigungen'), 'ios-test', {
    embeds: [{
      title: '📱 iPhone-Tester gesucht',
      url: rel.html_url,
      description: [
        'OpenPulse soll aufs iPhone kommen. Die erste Testversion ist da, lief aber noch auf keinem echten iPhone. **Hilfst du uns beim Testen?**',
        '**Das brauchst du**\n• iPhone oder iPad mit iOS 16 oder neuer\n• Windows-PC oder Mac und ein USB-Kabel\n• Apple-Account, kostenlos reicht (am besten ein zweiter)\n• Etwa 20 Minuten Zeit',
        '**Das machst du**\n1. Am Computer **iloader** installieren (bei Windows auch iTunes)\n2. Unten die **iPhone-Datei** herunterladen\n3. iPhone mit dem Kabel anschliessen und in iloader anmelden\n4. Auf **„IPA importieren“** klicken und die Datei auswählen\n5. Am iPhone dem Account vertrauen und den Entwicklermodus einschalten\n\nJeder Schritt steht genau in der Anleitung unten. Alles ist kostenlos. Nach 7 Tagen musst du sie auf dieselbe Art erneuern, das verlangt Apple.',
        '**Das testest du**\n• Spielt ein Song, auch bei gesperrtem Bildschirm?\n• Spielt ein Video, auch im Vollbild?\n• Gehen Suche und Download?',
        `**Dann melden**\nSchreib in ${mention('allgemein', 0)}, was geht, mit iPhone-Modell und iOS-Version. Fehler bitte in ${mention('fehler-melden', 15)}. Keine Passwörter schicken.`,
      ].join('\n\n'),
      color: COLOR,
      thumbnail: { url: ICON },
      timestamp: rel.published_at,
    }],
    components: linkButtons([['Anleitung öffnen', rel.html_url], ['iPhone-Datei', ipa.browser_download_url]]),
  }, true);
}

// ═══ 2. OpenPulse Dev → #dev-builds ═══

const VIEW = 1n << 10n, SEND = 1n << 11n, REACT = 1n << 6n, HISTORY = 1n << 16n, THREADS = (1n << 35n) | (1n << 38n);
const bits = (...xs) => xs.reduce((a, b) => a | b, 0n).toString();

// #dev-builds is created next to #updates if it is missing: readable for Tester and team, only the bot writes.
async function devChannel() {
  const existing = channels.find((c) => c.name === 'dev-builds' && c.type === 0);
  if (existing || !TOKEN) return existing || channel('dev-builds');
  const updates = channel('updates');
  const allow = (name, ...p) => roleId(name) && { id: roleId(name), type: 0, allow: bits(...p), deny: '0' };
  const ch = await api('POST', `/guilds/${guild.id}/channels`, {
    name: 'dev-builds',
    type: 0,
    parent_id: updates && updates.parent_id,
    position: updates ? updates.position + 1 : undefined,
    topic: 'OpenPulse Dev: jeder neue Testbuild, sobald er fertig ist. Nur für Tester – kann Fehler enthalten.',
    permission_overwrites: [
      { id: guild.id, type: 0, allow: '0', deny: bits(VIEW, SEND, THREADS) },
      allow('Tester', VIEW, HISTORY, REACT),
      allow('OpenPulse-Team', VIEW, HISTORY, REACT, SEND),
      allow('Moderator', VIEW, HISTORY, REACT, SEND),
      allow('Admin', VIEW, HISTORY, REACT, SEND),
    ].filter(Boolean),
  });
  if (ch) { channels.push(ch); log('✨ #dev-builds angelegt'); }
  return ch || { id: 'dev-builds', name: 'dev-builds', type: 0 };
}

async function devBuild() {
  let rel;
  try { rel = await gh('/releases/tags/dev'); } catch { log('Dev: kein Pre-Release „dev“'); return; }
  const apk = rel.assets.find((a) => /universal.*\.apk$/.test(a.name)) || rel.assets.find((a) => a.name.endsWith('.apk'));
  if (!apk) { log('Dev: Release noch ohne APK'); return; }
  const version = (rel.name.match(/\d[\d.]*-dev\.\d+/) || [rel.target_commitish.slice(0, 7)])[0];
  let changes = (rel.body || '').trim();
  // Its own version once that is out, so a later release does not rewrite what this build was.
  const base = stable.find((s) => version.startsWith(s.tag_name.slice(1) + '-')) || stable[0];
  if (base) {
    try {
      const cmp = await gh(`/compare/${base.tag_name}...${rel.target_commitish}`);
      const titles = commitTitles(cmp.commits).reverse(); // newest first
      if (titles.length) changes = `**Neu seit ${base.tag_name}:**\n` + titles.slice(0, 10).map((t) => '• ' + t).join('\n')
        + (titles.length > 10 ? `\n… und ${titles.length - 10} weitere` : '');
      // Built together with a release: nothing is newer, so say what that release brought.
      else changes = `**Gleicher Stand wie ${base.tag_name}:**\n\n` + await notes(base, stable[stable.indexOf(base) + 1]);
    } catch { /* keep the release text */ }
  }
  const ch = await devChannel();
  const res = await post(ch, `dev-${version}`, {
    embeds: [{
      title: `🧪 OpenPulse Dev ${version}`,
      url: rel.html_url,
      description: (changes || 'Neuer Testbuild.') + '\n\nInstalliert sich neben der normalen App. Kann Fehler enthalten – bitte in <#'
        + (channel('fehler-melden', [15]) || { id: '0' }).id + '> melden.',
      color: DEV_COLOR,
      timestamp: rel.published_at,
    }],
    components: linkButtons([['Dev-APK herunterladen', apk.browser_download_url], ['Auf GitHub', rel.html_url]]),
  }, true);
  // Older dev posts that only say "OpenPulse x.y.z", or carry another version's notes, get their own.
  for (const m of TOKEN ? await api('GET', `/channels/${ch.id}/messages?limit=50`) : []) {
    const embed = (m.embeds || [])[0];
    const own = mine(m) && embed && (embed.title || '').match(/(\d+\.\d+\.\d+)-dev/);
    const of = own && stable.find((s) => s.tag_name === 'v' + own[1]);
    const said = of && (embed.description || '').match(/^(?:OpenPulse |\*\*Gleicher Stand wie v)(\d+\.\d+\.\d+)/);
    if (!said || (said[0].startsWith('**') && said[1] === own[1])) continue;
    const tail = embed.description.lastIndexOf('\n\nInstalliert sich');
    const description = `**Gleicher Stand wie ${of.tag_name}:**\n\n` + await notes(of, stable[stable.indexOf(of) + 1]) + (tail < 0 ? '' : embed.description.slice(tail));
    const { title, url, color, timestamp, footer } = embed;
    if (!DRY) await api('PATCH', `/channels/${ch.id}/messages/${m.id}`, { embeds: [{ title, url, color, timestamp, footer: { text: footer.text, icon_url: ICON }, description }], allowed_mentions: { parse: [] } });
    log(`✎ #${ch.name}: Beschreibung nachgetragen (${title})`);
  }
  // Older dev posts point at a deleted release: drop their buttons.
  if (res && res.recent) {
    for (const m of res.recent) {
      if (mine(m) && /dev-\d/.test(footerOf(m)) && !footerOf(m).includes(`dev-${version}`) && (m.components || []).length) {
        await api('PATCH', `/channels/${ch.id}/messages/${m.id}`, { components: [] });
        log(`   alter Dev-Post ${footerOf(m).split('· ')[1]}: Knöpfe entfernt`);
      }
    }
  }
}

// ═══ 3. Foren #fehler-melden / #ideen ↔ GitHub-Issues ═══

const FORUMS = [
  { name: 'fehler-melden', kind: 'Fehler', label: 'bug', done: '✅ Behoben', open: ['🔍 In Arbeit'],
    doneText: (v) => v ? `Behoben in **OpenPulse ${v}** – einfach aktualisieren.` : 'Behoben! Der Fix kommt mit der nächsten Version, in OpenPulse Dev ist er meist schon drin.' },
  { name: 'ideen', kind: 'Idee', label: 'enhancement', done: '✅ Umgesetzt', open: ['📌 Geplant'],
    doneText: (v) => v ? `Umgesetzt in **OpenPulse ${v}** – einfach aktualisieren.` : 'Umgesetzt! Kommt mit der nächsten Version, in OpenPulse Dev ist es meist schon drin.' },
];
const ORIGIN = 'discord-forum';  // issue came from a forum post
const NOTIFIED = 'discord-gemeldet'; // closing was posted in the forum
const LABELS = {
  [ORIGIN]: ['5865f2', 'Aus dem Discord-Forum übernommen'],
  [NOTIFIED]: ['c5def5', 'Ergebnis wurde im Discord-Forum gemeldet'],
  android: ['3ddc84', 'Android'], windows: ['0ea5e9', 'Windows'], musik: ['7c5cff', 'Musik'],
  videos: ['ff4f9a', 'Videos'], design: ['f59e0b', 'Design'], discord: ['5865f2', 'Discord-Status und -Anmeldung'],
};
const threadMarker = (body) => ((body || '').match(/<!-- discord-thread:(\d+) -->/) || [])[1];
const threadUrl = (id) => `https://discord.com/channels/${guild.id}/${id}`;
const snowflakeDate = (id) => new Date(Number(BigInt(id) >> 22n) + 1420070400000);

async function ensureLabels() {
  const have = new Set((await gh('/labels?per_page=100')).map((l) => l.name));
  for (const [name, [color, description]] of Object.entries(LABELS)) {
    if (!have.has(name)) { await gh('/labels', 'POST', { name, color, description }); log(`✨ Label „${name}“ angelegt`); }
  }
}

async function linkedIssues() {
  const all = [];
  for (let page = 1; page <= 5; page++) {
    const batch = await gh(`/issues?labels=${ORIGIN}&state=all&per_page=100&page=${page}`);
    all.push(...batch);
    if (batch.length < 100) break;
  }
  return all.filter((i) => !i.pull_request && threadMarker(i.body));
}

// Writes into a forum post, which may be archived (Discord archives quiet posts after a few days).
async function inThread(thread, fn) {
  const archived = thread.thread_metadata && thread.thread_metadata.archived;
  if (archived) await api('PATCH', `/channels/${thread.id}`, { archived: false });
  try { await fn(); } finally { if (archived) await api('PATCH', `/channels/${thread.id}`, { archived: true }).catch(() => {}); }
}

async function forums() {
  if (!TOKEN) { log('Foren: ohne Discord-Token übersprungen'); return; }
  await ensureLabels();
  const issues = await linkedIssues();
  const byThread = new Map(issues.map((i) => [threadMarker(i.body), i]));
  const active = (await api('GET', `/guilds/${guild.id}/threads/active`)).threads || [];

  const forumOf = new Map(); // forum channel id → its settings and tag lookup
  for (const f of FORUMS) {
    const forum = channel(f.name, [15]);
    if (!forum) continue;
    const tagName = (id) => ((forum.available_tags || []).find((t) => t.id === id) || {}).name;
    const tagId = (name) => ((forum.available_tags || []).find((t) => t.name === name) || {}).id;
    forumOf.set(forum.id, { f, tagId });

    // New posts → issues
    for (const t of active.filter((x) => x.parent_id === forum.id)) {
      if (byThread.has(t.id) || (t.applied_tags || []).includes(tagId(f.done))) continue;
      const first = await api('GET', `/channels/${t.id}/messages/${t.id}`).catch(() => null);
      if (!first || first.author.bot) continue;
      const topics = (t.applied_tags || []).map(tagName).filter(Boolean).map((n) => n.toLowerCase()).filter((n) => LABELS[n]);
      const files = (first.attachments || []).length;
      const body = [
        (first.content || '').trim() || '_(kein Text)_',
        '',
        '---',
        `${f.kind} aus dem Discord-Forum #${f.name}, ${snowflakeDate(t.id).toISOString().slice(0, 10)}: [Beitrag öffnen](${threadUrl(t.id)})`
          + (files ? ` · ${files} ${files === 1 ? 'Anhang' : 'Anhänge'} im Beitrag` : ''),
        '',
        `<!-- discord-thread:${t.id} -->`,
      ].join('\n');
      const issue = await gh('/issues', 'POST', { title: t.name.slice(0, 250), body, labels: [f.label, ORIGIN, ...topics] });
      log(`✓ #${f.name} „${t.name}“ → Issue ${issue ? '#' + issue.number : '(neu)'}`);
      if (!issue) continue;
      byThread.set(t.id, issue);
      await inThread(t, () => api('POST', `/channels/${t.id}/messages`, {
        allowed_mentions: { parse: [] },
        embeds: [{
          color: COLOR,
          description: `Danke! ${f.kind === 'Fehler' ? 'Dein Fehler' : 'Deine Idee'} ist jetzt auf GitHub als **[#${issue.number}](${issue.html_url})** erfasst (öffentlich).\nSobald das erledigt ist, bekommst du hier Bescheid.`,
          footer: { text: 'OpenPulse · GitHub', icon_url: ICON },
        }],
      }));
    }
  }

  // Closed issues → "✅ Behoben / Umgesetzt" and a reply; reopened ones lose the tag again
  for (const issue of issues) {
    const tid = threadMarker(issue.body);
    const notified = issue.labels.some((l) => l.name === NOTIFIED);
    const closed = issue.state === 'closed';
    if (closed === notified) continue;
    const t = await api('GET', `/channels/${tid}`).catch(() => null);
    const where = t && forumOf.get(t.parent_id);
    if (!where) { // post deleted or forum gone: nothing to tell anymore
      if (closed) await gh(`/issues/${issue.number}/labels`, 'POST', { labels: [NOTIFIED] });
      continue;
    }
    const { f, tagId } = where;
    const tags = (t.applied_tags || []).filter((id) => id !== tagId(f.done) && !f.open.map(tagId).includes(id));
    if (closed) {
      const completed = issue.state_reason !== 'not_planned';
      const fixedIn = completed && [...stable].reverse().find((r) => new Date(r.published_at) > new Date(issue.closed_at));
      const text = completed
        ? f.doneText(fixedIn && fixedIn.tag_name.replace(/^v/, ''))
        : 'Das Team hat dieses Thema geschlossen (nicht geplant oder schon vorhanden).';
      await inThread(t, async () => {
        await api('POST', `/channels/${tid}/messages`, {
          allowed_mentions: { parse: [] },
          embeds: [{ color: completed ? 0x22c55e : 0x64748b, description: `${completed ? '✅ ' : ''}${text}\n[GitHub #${issue.number}](${issue.html_url})`, footer: { text: 'OpenPulse · GitHub', icon_url: ICON } }],
        });
        if (completed && tagId(f.done)) await api('PATCH', `/channels/${tid}`, { applied_tags: [...tags, tagId(f.done)].slice(0, 5) });
      });
      await gh(`/issues/${issue.number}/labels`, 'POST', { labels: [NOTIFIED] });
      log(`✓ #${f.name} „${t.name}“: Issue #${issue.number} geschlossen gemeldet`);
    } else {
      await inThread(t, () => api('PATCH', `/channels/${tid}`, { applied_tags: tags }));
      await gh(`/issues/${issue.number}/labels/${NOTIFIED}`, 'DELETE');
      log(`✓ #${f.name} „${t.name}“: Issue #${issue.number} wieder offen`);
    }
  }
}

// ═══ 4. Wochenrückblick → #allgemein ═══

function isoWeek(d) {
  const t = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
  t.setUTCDate(t.getUTCDate() + 4 - (t.getUTCDay() || 7));
  const year = t.getUTCFullYear();
  return [year, Math.ceil(((t - Date.UTC(year, 0, 1)) / 864e5 + 1) / 7)];
}

async function weekly() {
  const now = new Date();
  const since = new Date(now - 7 * 864e5);
  const [year, week] = isoWeek(now);
  const commits = await gh(`/commits?sha=main&since=${since.toISOString()}&per_page=100`);
  const titles = commitTitles(commits);
  const newReleases = stable.filter((r) => new Date(r.published_at) >= since).reverse();
  const closed = (await gh(`/issues?state=closed&since=${since.toISOString()}&per_page=100`))
    .filter((i) => !i.pull_request && i.state_reason === 'completed' && new Date(i.closed_at) >= since);
  const fixed = closed.filter((i) => i.labels.some((l) => l.name === 'bug'));
  const done = closed.filter((i) => i.labels.some((l) => l.name === 'enhancement'));

  let community = null;
  if (TOKEN) {
    const g = await api('GET', `/guilds/${guild.id}?with_counts=true`);
    let joined = null;
    try {
      const members = await api('GET', `/guilds/${guild.id}/members?limit=1000`);
      joined = members.filter((m) => !m.user.bot && new Date(m.joined_at) >= since).length;
    } catch { /* needs the Server Members Intent */ }
    community = `**${g.approximate_member_count}** Mitglieder` + (joined !== null ? `, **${joined}** neu diese Woche` : '');
  }

  const list = (items, fmt, max = 6) => items.slice(0, max).map(fmt).join('\n') + (items.length > max ? `\n… und ${items.length - max} weitere` : '');
  const fields = [];
  if (newReleases.length) fields.push({ name: '🚀 Neue Versionen', value: newReleases.map((r) => `[${r.tag_name}](${r.html_url})`).join(' · ') });
  if (titles.length) fields.push({ name: `🛠️ ${titles.length} Änderung${titles.length === 1 ? '' : 'en'}`, value: list(titles, (t) => '• ' + t) });
  if (fixed.length) fields.push({ name: `🐞 ${fixed.length} Fehler behoben`, value: list(fixed, (i) => `• [${i.title}](${i.html_url})`, 5) });
  if (done.length) fields.push({ name: `💡 ${done.length} Idee${done.length === 1 ? '' : 'n'} umgesetzt`, value: list(done, (i) => `• [${i.title}](${i.html_url})`, 5) });
  if (community) fields.push({ name: '👥 Community', value: community });
  for (const f of fields) f.value = f.value.slice(0, 1024);

  await post(channel('allgemein'), `woche-${year}-${week}`, {
    embeds: [{
      title: `📅 OpenPulse – Woche ${week}`,
      description: fields.length > 1 ? 'Das ist diese Woche passiert:' : 'Eine ruhige Woche – nächste Woche geht es weiter.',
      color: COLOR,
      thumbnail: { url: ICON },
      fields,
      timestamp: now.toISOString(),
    }],
  });
}

// ═══ 5. Boosts → #server-boosts ═══

// #server-boosts is created below #allgemein if it is missing: everyone reads, only the bot writes.
async function boostChannel() {
  const existing = channels.find((c) => c.name === 'server-boosts' && c.type === 0);
  if (existing || !TOKEN) return existing || channel('server-boosts');
  const below = channel('allgemein');
  const ch = await api('POST', `/guilds/${guild.id}/channels`, {
    name: 'server-boosts',
    type: 0,
    parent_id: below && below.parent_id,
    position: below ? below.position + 1 : undefined,
    topic: 'Danke an alle, die den Server boosten 💜',
    permission_overwrites: [
      { id: guild.id, type: 0, allow: bits(VIEW, HISTORY, REACT), deny: bits(SEND, THREADS) },
      { id: me, type: 1, allow: bits(VIEW, SEND), deny: '0' },
    ],
  });
  if (ch) { channels.push(ch); log('✨ #server-boosts angelegt'); }
  return ch || { id: 'server-boosts', name: 'server-boosts', type: 0 };
}

async function boosts() {
  if (!TOKEN) return;
  const ch = await boostChannel();
  const from = (await api('GET', `/guilds/${guild.id}`)).system_channel_id;
  if (!from || from === ch.id) return;
  // Message types 8 to 11: a boost, and a boost that reached level 1, 2 or 3.
  const found = (await api('GET', `/channels/${from}/messages?limit=100`)).filter((m) => m.type >= 8 && m.type <= 11).reverse();
  for (const m of found) {
    const level = m.type - 8;
    await post(ch, `boost-${m.id}`, {
      embeds: [{
        title: '💜 Neuer Server-Boost',
        description: `Danke, <@${m.author.id}>!` + (level ? `\nDer Server hat jetzt **Level ${level}**.` : ''),
        color: 0xf47fff,
        thumbnail: m.author.avatar ? { url: `https://cdn.discordapp.com/avatars/${m.author.id}/${m.author.avatar}.png` } : undefined,
        timestamp: m.timestamp,
      }],
    });
    await api('DELETE', `/channels/${from}/messages/${m.id}`);
  }
}

// ═══ 6. #wrapped, slash commands, logo and welcome text (--setup) ═══

// #wrapped is created next to #musik-teilen, with the same permissions.
async function wrappedChannel() {
  if (channels.some((c) => c.name === 'wrapped' && c.type === 0)) return;
  const music = channel('musik-teilen');
  const ch = await api('POST', `/guilds/${guild.id}/channels`, {
    name: 'wrapped',
    type: 0,
    parent_id: music && music.parent_id,
    position: music ? music.position + 1 : undefined,
    topic: 'Teile hier deinen Jahresrückblick aus OpenPulse.',
    permission_overwrites: music ? music.permission_overwrites : undefined,
  });
  if (!ch) return;
  channels.push(ch);
  log(`✨ #wrapped angelegt (${ch.id})`);
  await post(ch, 'wrapped-hilfe', {
    embeds: [{
      title: '🎉 Zeig dein Wrapped!',
      description: 'Welche Songs und Künstler haben dein Jahr geprägt?\n\n**1.** In OpenPulse **Einstellungen → Wrapped** öffnen\n**2.** Auf der letzten Karte **Teilen** drücken\n**3.** Das Bild hier posten',
      color: COLOR,
    }],
  });
}

// Discord checks the address before it takes it, so commands never appear without an answer behind them.
async function commands() {
  if (!COMMANDS_URL) return;
  await api('PATCH', '/applications/@me', { interactions_endpoint_url: COMMANDS_URL });
  const app = await api('GET', '/applications/@me');
  // Registered for the whole app, not just this server: that is what gives the bot its commands badge.
  await api('PUT', `/applications/${app.id}/commands`, [
    { name: 'wrapped', type: 1, description: 'So teilst du deinen Jahresrückblick aus OpenPulse' },
  ]);
  await api('PUT', `/applications/${app.id}/guilds/${guild.id}/commands`, []);
  log('✎ Befehle eingetragen');
}

// Carl-bot hands out the roles people pick themselves, and writes the log. A bot can only give out
// roles below its own, so its role moves right above those and stays under everything else.
const CARL = '235148962103951360';
async function carlBot() {
  const carl = roles.find((r) => r.tags && r.tags.bot_id === CARL);
  if (!carl) return;
  const picks = roles.filter((r) => /^(🎵|🎬|📱|💻|🔔) /u.test(r.name));
  if (picks.some((r) => r.position >= carl.position)) {
    const order = roles.filter((r) => r.id !== guild.id && r.id !== carl.id).sort((a, b) => a.position - b.position);
    const top = Math.max(...picks.map((r) => order.indexOf(r)));
    order.splice(top + 1, 0, carl);
    const moved = order.map((r, i) => ({ id: r.id, position: i + 1 })).slice(0, top + 2);
    await api('PATCH', `/guilds/${guild.id}/roles`, moved);
    log('✎ Carl-bot steht über den wählbaren Rollen');
  }
  const VIEW = 1 << 10, SEND = 1 << 11, EMBED = 1 << 14, HISTORY = 1 << 16, REACT = 1 << 6;
  for (const [name, allow] of [['willkommen', VIEW | SEND | EMBED | HISTORY | REACT], ['mod-log', VIEW | SEND | EMBED | HISTORY]]) {
    const ch = channel(name);
    if (!ch || (ch.permission_overwrites || []).some((o) => o.id === carl.id)) continue;
    await api('PUT', `/channels/${ch.id}/permissions/${carl.id}`, { type: 0, allow: String(allow), deny: '0' });
    log(`✎ Carl-bot darf in #${name} schreiben`);
  }
}

async function setup() {
  if (!TOKEN) return;
  await carlBot();
  await wrappedChannel();
  await commands();
  const png = (name) => 'data:image/png;base64,' + readFileSync(new URL(`../asset/${name}`, import.meta.url)).toString('base64');
  // Round pictures for the round avatars, the app's own rounded square for the server, which Discord
  // shows as a rounded square: the round logo showed black corners there.
  const round = png('openpulse-round.png');
  await api('PATCH', '/users/@me', { avatar: round });
  await api('PATCH', '/applications/@me', { icon: round });
  await api('PATCH', `/guilds/${guild.id}`, { icon: png('openpulse-icon.png') });
  log('✎ Logo von Bot, App und Server erneuert');

  // Posts sent before the logo changed still show the picture Discord kept for the old address.
  for (const name of ['updates', 'ankündigungen', 'dev-builds', 'allgemein']) {
    const ch = channel(name);
    if (!ch) continue;
    const old = (await api('GET', `/channels/${ch.id}/messages?limit=100`))
      .filter((m) => mine(m) && (m.embeds || []).some((e) => [e.footer?.icon_url, e.thumbnail?.url].some((u) => u && u.startsWith(ICON_FILE) && u !== ICON)));
    for (const m of old) {
      const embeds = m.embeds.map((e) => ({
        title: e.title, url: e.url, description: e.description, color: e.color, timestamp: e.timestamp, fields: e.fields,
        footer: e.footer && { text: e.footer.text, icon_url: ICON },
        thumbnail: e.thumbnail && { url: e.thumbnail.url.startsWith(ICON_FILE) ? ICON : e.thumbnail.url },
      }));
      await api('PATCH', `/channels/${ch.id}/messages/${m.id}`, { embeds, allowed_mentions: { parse: [] } });
    }
    log(`✎ #${name}: Logo in ${old.length} Nachrichten erneuert`);
  }

  const hello = channel('willkommen');
  const text = hello && (await api('GET', `/channels/${hello.id}/messages?limit=100`)).find((m) => mine(m) && m.content.includes('Für Android und Windows.'));
  if (text) {
    await api('PATCH', `/channels/${hello.id}/messages/${text.id}`, {
      content: text.content.replace('Für Android und Windows.', 'Für Windows, macOS, Linux und Android.'), allowed_mentions: { parse: [] },
    });
    log('✎ #willkommen: Text aktualisiert');
  }
}

// ═══ main ═══

if (TOKEN) {
  me = (await api('GET', '/users/@me')).id;
  const guilds = await api('GET', '/users/@me/guilds');
  guild = guilds.find((g) => /openpulse/i.test(g.name)) || guilds[0];
  if (!guild) throw new Error('Der Bot ist auf keinem Server – erst über den Einladungslink hinzufügen.');
  channels = await api('GET', `/guilds/${guild.id}/channels`);
  roles = await api('GET', `/guilds/${guild.id}/roles`);
  log(`Server: ${guild.name}${DRY ? ' (Probelauf: es wird nichts gesendet)' : ''}`);
} else {
  log('Probelauf ohne Token: Discord wird nicht gelesen, es wird nichts gesendet.');
}
stable = (await gh('/releases?per_page=30')).filter((r) => !r.draft && !r.prerelease);

// Each part on its own: one failing part must not stop the others.
let failed = false;
for (const [name, run] of [['Releases', releases], ['iPhone-Test', iosTest], ['Dev-Builds', devBuild], ['Foren', forums], ['Boosts', boosts], ...(SETUP ? [['Einrichtung', setup]] : []), ...(WEEKLY ? [['Wochenrückblick', weekly]] : [])]) {
  try { await run(); } catch (e) { failed = true; console.error(`✗ ${name}: ${e.message}`); }
}
if (failed) process.exit(1);
