// Shared by the tools and charts pages. The pages are written in German; everyone whose browser
// is not set to German reads the English in data-en.
const german = (navigator.language || 'de').toLowerCase().startsWith('de');
export const t = (de, en) => (german ? de : en);

// The pages moved. Links in older versions of the app still lead to the old address.
if (location.hostname.endsWith('.github.io')) {
  location.replace(`https://openpulse-app.pages.dev${location.pathname.replace(/^\/OpenPulse/, '')}${location.search}${location.hash}`);
}

const PROBLEMS = {
  'signed-out': t('Melde dich zuerst an.', 'Sign in first.'),
  forbidden: t('Das darfst du nicht.', 'You are not allowed to do that.'),
  invite: t('Diese Einladung gilt nicht mehr. Lass dir eine neue schicken.', 'This invitation is no longer valid. Ask for a new one.'),
  'no-account': t('Für dieses Discord-Konto gibt es noch kein OpenPulse-Konto. Dafür brauchst du eine Einladung.', 'There is no OpenPulse account for this Discord account yet. You need an invitation for that.'),
  name: t('Der Name muss 2 bis 30 Zeichen lang sein.', 'The name must be 2 to 30 characters long.'),
  taken: t('Diesen Namen gibt es schon. Nimm einen anderen.', 'This name is taken. Choose another one.'),
  password: t('Name oder Passwort stimmt nicht.', 'The name or password is wrong.'),
  locked: t('Zu viele falsche Versuche. Warte fünf Minuten.', 'Too many wrong tries. Wait five minutes.'),
  passkey: t('Das hat mit diesem Gerät nicht geklappt. Versuch es noch einmal.', 'That did not work with this device. Try again.'),
  'passkey-unknown': t('Dieser Passkey gehört zu keinem Konto mehr.', 'This passkey no longer belongs to an account.'),
  discord: t('Die Anmeldung bei Discord hat nicht geklappt. Versuch es noch einmal.', 'Signing in with Discord did not work. Try again.'),
  blocked: t('Dieses Konto ist gesperrt.', 'This account is blocked.'),
  owner: t('Das Konto des Inhabers lässt sich nicht löschen.', 'The account of the owner cannot be deleted.'),
  title: t('Gib deinen Charts einen Namen.', 'Give your charts a name.'),
  'no-songs': t('Füge mindestens einen Song hinzu.', 'Add at least one song.'),
  'many-songs': t('Charts können höchstens 500 Songs haben.', 'Charts can have at most 500 songs.'),
  'many-lists': t('Du hast schon 50 Charts. Lösche zuerst alte.', 'You already have 50 charts. Delete old ones first.'),
  picture: t('Dieses Bild lässt sich nicht verwenden. Nimm ein JPG, PNG oder WebP.', 'This picture cannot be used. Take a JPG, PNG or WebP.'),
  missing: t('Das gibt es nicht mehr.', 'This no longer exists.'),
  link: t('Das ist kein Link zu einer Playlist oder einem Album von Spotify oder Apple Music.', 'That is not a link to a playlist or an album on Spotify or Apple Music.'),
  'not-found': t('Unter diesem Link sind keine Songs zu finden. Ist die Playlist öffentlich?', 'There are no songs at this link. Is the playlist public?'),
  unreachable: t('Das ist gerade nicht erreichbar. Versuch es in ein paar Minuten noch einmal.', 'This cannot be reached right now. Try again in a few minutes.'),
};
export const explain = (code) => PROBLEMS[code] || PROBLEMS.unreachable;

/** Asks our service (functions/api). A refusal is thrown as an Error that says why; its code is in [code]. */
export async function api(method, path, data) {
  let answer;
  let content = null;
  try {
    answer = await fetch(`/api/${path}`, { method, ...(data && { body: JSON.stringify(data), headers: { 'Content-Type': 'application/json' } }) });
    if (answer.status !== 204) content = await answer.json();
  } catch (error) {
    console.error(error);
  }
  if (answer && answer.ok) return content;
  const code = (content && content.error) || 'unreachable';
  throw Object.assign(new Error(explain(code)), { code });
}

if (!german) {
  document.documentElement.lang = 'en';
  for (const element of document.querySelectorAll('[data-en]')) element.textContent = element.dataset.en;
}

/** An element with its attributes and children. Text stays text: names come from other people. */
export function element(tag, attributes = {}, ...children) {
  const made = document.createElement(tag);
  for (const [name, value] of Object.entries(attributes)) {
    if (name.startsWith('on')) made.addEventListener(name.slice(2), value);
    else if (value !== null && value !== false) made.setAttribute(name, value === true ? '' : value);
  }
  made.append(...children);
  return made;
}

export function say(message, bad = false) {
  const status = document.getElementById('status');
  status.textContent = message;
  status.classList.toggle('bad', bad);
}

/** Saves the file OpenPulse imports. */
export function save(name, data) {
  const url = URL.createObjectURL(new Blob([JSON.stringify(data)], { type: 'application/json' }));
  const clean = name.replace(/[\\/:*?"<>|\u0000-\u001f]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 80) || 'Playlist';
  element('a', { href: url, download: `OpenPulse - ${clean}.json` }).click();
  setTimeout(() => URL.revokeObjectURL(url), 10000);
  const next = document.getElementById('next');
  if (next) next.hidden = false;
}
