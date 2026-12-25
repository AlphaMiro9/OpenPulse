// Shared by the tools and charts pages. The pages are written in German; everyone whose browser
// is not set to German reads the English in data-en.
const german = (navigator.language || 'de').toLowerCase().startsWith('de');
export const t = (de, en) => (german ? de : en);
export const SERVICE = 'https://openpulse-discord.openpulse-app.workers.dev';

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
  document.getElementById('next').hidden = false;
}
