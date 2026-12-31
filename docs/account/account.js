import { api, element, explain, say, t } from '../site.js';
import { edit } from './editor.js';
import { addPasskey, hasPasskeys, setPassword, signIn, useDiscord, usePasskey } from './signin.js';

const $ = (id) => document.getElementById(id);
const WAYS = { password: t('Passwort', 'password'), passkey: t('Gerät (Fingerabdruck, Gesicht oder PIN)', 'device (fingerprint, face or PIN)'), discord: 'Discord' };
const ROLES = { owner: t('Inhaber', 'Owner'), admin: 'Admin', partner: 'Partner' };
/** What stands in the history, see functions/lib/log.js. */
const ACTIONS = {
  joined: (about) => t(`ist neu dabei als ${ROLES[about]}`, `joined as ${ROLES[about]}`),
  invited: (about) => t(`hat einen Einladungslink für ${ROLES[about]} gemacht`, `made an invitation for: ${ROLES[about]}`),
  reset: (about) => t(`hat ${about} einen neuen Anmeldelink gemacht`, `made a new sign-in link for ${about}`),
  revoked: (about) => t(`hat eine Einladung für ${ROLES[about]} zurückgezogen`, `withdrew an invitation for: ${ROLES[about]}`),
  blocked: (about) => t(`hat ${about} gesperrt`, `blocked ${about}`),
  unblocked: (about) => t(`hat ${about} entsperrt`, `unblocked ${about}`),
  promoted: (about) => t(`hat ${about} zum Admin gemacht`, `made ${about} an admin`),
  demoted: (about) => t(`hat ${about} zum Partner gemacht`, `made ${about} a partner`),
  removed: (about) => t(`hat das Konto ${about} gelöscht`, `deleted the account ${about}`),
  published: (about) => t(`hat „${about}“ veröffentlicht`, `published “${about}”`),
  changed: (about) => t(`hat „${about}“ geändert`, `changed “${about}”`),
  deleted: (about) => t(`hat „${about}“ gelöscht`, `deleted “${about}”`),
  pinned: (about) => t(`hat „${about}“ angeheftet`, `pinned “${about}”`),
  unpinned: (about) => t(`hat „${about}“ gelöst`, `unpinned “${about}”`),
};
const when = new Intl.DateTimeFormat(t('de-CH', 'en'), { dateStyle: 'medium', timeStyle: 'short' });
const fragment = new URLSearchParams(location.hash.slice(1));
let invite = fragment.get('invite');
let user = null;
// The server decides, this only hides what it would refuse.
const isAdmin = () => user?.role === 'owner' || user?.role === 'admin';
const manages = (account) => (user.role === 'owner' ? account.role !== 'owner' : account.role === 'partner');

/** Runs what a button does: one at a time, and whatever goes wrong is shown. */
async function run(button, action) {
  button.disabled = true;
  say('');
  try {
    await action();
  } catch (error) {
    // The person closed the window of the browser that asks for the fingerprint.
    if (error.name === 'NotAllowedError' || error.name === 'AbortError') return;
    console.error(error);
    say(error.code ? error.message : explain('passkey'), true);
    $('status').scrollIntoView({ block: 'center' });
  } finally {
    button.disabled = false;
  }
}
const on = (id, action) => $(id).addEventListener('click', () => run($(id), action));

// Tabs. Arrow keys move between them, as in every other row of tabs.
const TABS = ['charts', 'admin', 'overview', 'access'];
function open(name) {
  if (!TABS.includes(name) || $(`tab-${name}`).hidden) name = 'charts';
  for (const tab of TABS) {
    const chosen = tab === name;
    $(tab).hidden = !chosen;
    $(`tab-${tab}`).setAttribute('aria-selected', chosen);
    $(`tab-${tab}`).tabIndex = chosen ? 0 : -1;
  }
  sessionStorage.setItem('tab', name);
}
for (const tab of TABS) {
  $(`tab-${tab}`).addEventListener('click', () => { say(''); open(tab); });
  $(`tab-${tab}`).addEventListener('keydown', (event) => {
    const step = { ArrowRight: 1, ArrowLeft: -1 }[event.key];
    if (!step) return;
    event.preventDefault();
    const shown = TABS.filter((name) => !$(`tab-${name}`).hidden);
    const next = $(`tab-${shown[(shown.indexOf(tab) + step + shown.length) % shown.length]}`);
    next.click();
    next.focus();
  });
}

/** The eye next to a password shows what was typed. */
function reveal(eye, shown) {
  eye.previousElementSibling.type = shown ? 'text' : 'password';
  eye.setAttribute('aria-pressed', shown);
  eye.title = shown ? t('Passwort verbergen', 'Hide password') : t('Passwort anzeigen', 'Show password');
  eye.setAttribute('aria-label', t('Passwort anzeigen', 'Show password'));
}
const eyes = document.querySelectorAll('.eye');
const cover = () => eyes.forEach((eye) => reveal(eye, false));
eyes.forEach((eye) => eye.addEventListener('click', () => reveal(eye, eye.previousElementSibling.type === 'password')));
cover();

function ask(question, yes) {
  $('question').textContent = question;
  $('yes').textContent = yes;
  $('ask').returnValue = '';
  $('ask').showModal();
  return new Promise((resolve) => { $('ask').addEventListener('close', () => resolve($('ask').returnValue === 'yes'), { once: true }); });
}

const entry = (list, author, ...buttons) => element('li', {}, element('div', { class: 'entry' },
  element('a', { class: 'name', href: `../charts/?list=${list.id}` }, list.title),
  element('span', { class: 'soft' }, [author, `${list.count} Songs`].filter(Boolean).join(' · ')), ...buttons));
const small = (label, action) => {
  const button = element('button', { type: 'button', class: 'small' }, label);
  button.addEventListener('click', () => run(button, action));
  return button;
};

function compose(list) {
  open('charts');
  edit(list, published);
}
const change = async (list) => compose(await api('GET', `lists/${list.id}`));
async function remove(list) {
  if (!await ask(t(`„${list.title}“ für alle löschen? Das lässt sich nicht rückgängig machen.`, `Delete “${list.title}” for everyone? This cannot be undone.`), t('Löschen', 'Delete'))) return;
  await api('DELETE', `lists/${list.id}`);
  await fill();
}

async function published(id) {
  await fill();
  say('');
  $('status').append(t('Deine Charts sind online: ', 'Your charts are online: '), element('a', { href: `../charts/?list=${id}` }, t('Ansehen', 'View')));
  $('status').scrollIntoView({ block: 'center' });
}

async function fill() {
  const { lists } = await api('GET', 'lists/mine');
  $('mine').replaceChildren(...lists.map((list) => entry(list, '', small(t('Bearbeiten', 'Edit'), () => change(list)), small(t('Löschen', 'Delete'), () => remove(list)))));
  if (!lists.length) $('mine').append(element('li', { class: 'soft' }, t('Noch keine. Du kannst sie hier zusammenstellen oder in OpenPulse eine Playlist veröffentlichen.', 'None yet. Put them together here, or publish a playlist in OpenPulse.')));
  if (!isAdmin()) return;
  const isOwner = user.role === 'owner';

  const [{ accounts }, all] = await Promise.all([api('GET', 'accounts'), api('GET', 'lists')]);
  $('accounts').replaceChildren(...accounts.map((account) => element('li', {}, element('div', { class: 'entry' },
    element('span', { class: 'name' }, account.name),
    element('span', { class: 'soft' }, [ROLES[account.role], `${account.lists} Charts`, account.blocked && t('gesperrt', 'blocked')].filter(Boolean).join(' · ')),
    ...(account.id === user.id ? [element('span', { class: 'soft' }, t('das bist du', 'this is you'))] : !manages(account) ? [] : [
      ...(isOwner ? [small(account.role === 'admin' ? t('Zu Partner machen', 'Make partner') : t('Zu Admin machen', 'Make admin'), () => setRole(account)),
        small(account.blocked ? t('Entsperren', 'Unblock') : t('Sperren', 'Block'), () => setBlocked(account))] : []),
      small(t('Neuer Anmeldelink', 'New sign-in link'), () => showInvite({ user: account.id }, t(`Mit diesem Link richtet ${account.name} die Anmeldung neu ein. Er gilt einmal und sieben Tage.`, `With this link ${account.name} sets up signing in again. It works once, for seven days.`))),
      small(t('Löschen', 'Delete'), () => removeAccount(account)),
    ])))));
  // Alone there is nobody to manage, so the page says where the buttons will be. An admin always sees the owner.
  if (accounts.length === 1) $('accounts').append(element('li', { class: 'soft' }, t('Noch niemand sonst. Lade oben jemanden ein: Neben jedem Konto kannst du dann den Rang ändern, sperren, einen neuen Anmeldelink machen und löschen.', 'Nobody else yet. Invite somebody above: next to each account you can then change the role, block, make a new sign-in link and delete.')));
  $('everything').replaceChildren(...all.lists.map((list) => entry(list, list.author, ...(isOwner ? [small(list.pinned ? t('Lösen', 'Unpin') : t('Anheften', 'Pin'), () => setPinned(list))] : []), small(t('Bearbeiten', 'Edit'), () => change(list)), small(t('Löschen', 'Delete'), () => remove(list)))));
  if (!all.lists.length) $('everything').append(element('li', { class: 'soft' }, isOwner
    ? t('Noch keine. Hier kannst du später alle Charts bearbeiten, löschen und anheften.', 'None yet. Later you can edit, delete and pin all charts here.')
    : t('Noch keine. Hier kannst du später alle Charts bearbeiten und löschen.', 'None yet. Later you can edit and delete all charts here.')));
  if (isOwner) await fillOverview(accounts, all.lists);
}

async function fillOverview(accounts, lists) {
  const [{ invites }, { log }] = await Promise.all([api('GET', 'invites'), api('GET', 'log')]);
  const count = (role) => accounts.filter((account) => account.role === role).length;
  $('numbers').replaceChildren(...[
    [t('Partner', 'Partners'), count('partner')], ['Admins', count('admin')], [t('Gesperrt', 'Blocked'), accounts.filter((account) => account.blocked).length],
    ['Charts', lists.length], ['Songs', lists.reduce((sum, list) => sum + list.count, 0)],
  ].map(([label, number]) => element('div', {}, element('dt', {}, label), element('dd', {}, String(number)))));
  $('invites').replaceChildren(...invites.map((open) => element('li', {}, element('div', { class: 'entry' },
    element('span', { class: 'name' }, open.name ? t(`Neue Anmeldung für ${open.name}`, `New sign-in for ${open.name}`) : ROLES[open.role]),
    element('span', { class: 'soft' }, [open.maker && t(`von ${open.maker}`, `by ${open.maker}`), t(`gilt bis ${when.format(open.until)}`, `until ${when.format(open.until)}`)].filter(Boolean).join(' · ')),
    small(t('Zurückziehen', 'Withdraw'), () => withdraw(open))))));
  if (!invites.length) $('invites').append(element('li', { class: 'soft' }, t('Keine.', 'None.')));
  $('log').replaceChildren(...log.map((entry) => element('li', { class: 'entry' },
    element('span', { class: 'event' }, element('strong', {}, entry.who), ` ${ACTIONS[entry.what]?.(entry.about) ?? entry.what}`),
    element('span', { class: 'soft' }, when.format(entry.at)))));
  if (!log.length) $('log').append(element('li', { class: 'soft' }, t('Noch nichts.', 'Nothing yet.')));
}

async function withdraw(open) {
  if (!await ask(t('Diese Einladung zurückziehen? Der Link geht danach nicht mehr.', 'Withdraw this invitation? The link stops working.'), t('Zurückziehen', 'Withdraw'))) return;
  await api('DELETE', `invites/${open.id}`);
  $('invitation').hidden = true;
  await fill();
}

async function setBlocked(account) {
  const blocked = !account.blocked;
  if (blocked && !await ask(t(`${account.name} sperren? Die Anmeldung geht dann nicht mehr und alle Charts sind versteckt. Gelöscht wird nichts, du kannst das Konto wieder entsperren.`, `Block ${account.name}? Signing in stops working and all charts are hidden. Nothing is deleted, you can unblock the account again.`), t('Sperren', 'Block'))) return;
  await api('PUT', `accounts/${account.id}/blocked`, { blocked });
  await fill();
}

async function setPinned(list) {
  await api('PUT', `lists/${list.id}/pinned`, { pinned: !list.pinned });
  await fill();
}

async function setRole(account) {
  const role = account.role === 'admin' ? 'partner' : 'admin';
  if (role === 'admin' && !await ask(t(`${account.name} zum Admin machen? Admins können Partner einladen und löschen und alle Charts ändern. Dein Konto können sie nicht antasten.`, `Make ${account.name} an admin? Admins can invite and delete partners and change all charts. They cannot touch your account.`), t('Zum Admin machen', 'Make admin'))) return;
  await api('PUT', `accounts/${account.id}`, { role });
  await fill();
}

async function removeAccount(account) {
  if (!await ask(t(`Das Konto von ${account.name} mit allen Charts löschen? Das lässt sich nicht rückgängig machen.`, `Delete the account of ${account.name} with all charts? This cannot be undone.`), t('Löschen', 'Delete'))) return;
  await api('DELETE', `accounts/${account.id}`);
  await fill();
}

async function showInvite(data, text) {
  const { invite: code } = await api('POST', 'invites', data);
  $('invitetext').textContent = text;
  $('invitelink').value = `${location.origin}/account/#invite=${code}`;
  $('invitation').hidden = false;
  $('invitelink').select();
  await fill();
}

/** Shows the page as it is for whoever is signed in now. */
async function show() {
  user = (await api('GET', 'me')).user;
  $('signin').hidden = !!user;
  $('inside').hidden = !user;
  $('tab-admin').hidden = !isAdmin();
  $('tab-overview').hidden = user?.role !== 'owner';
  open(user ? sessionStorage.getItem('tab') : 'charts');
  cover();
  $('inviteadmin').hidden = user?.role !== 'owner';
  $('invitation').hidden = $('newpassword').hidden = true;
  if (!user) {
    $('heading').textContent = t('Anmelden', 'Sign in');
    $('lead').textContent = t('Hier veröffentlichen OpenPulse und seine Partner eigene Charts. Zum Musikhören brauchst du kein Konto.', 'This is where OpenPulse and its partners publish their charts. You need no account to listen to music.');
    return;
  }
  $('heading').textContent = t(`Hallo ${user.name}`, `Hello ${user.name}`);
  $('lead').textContent = isAdmin() ? t(`Du bist ${ROLES[user.role]}.`, `Your role: ${ROLES[user.role]}.`) : t('Du bist Partner von OpenPulse.', 'You are a partner of OpenPulse.');
  $('who').value = user.name;
  $('logins').textContent = t(`Du kannst dich so anmelden: ${user.logins.map((way) => WAYS[way]).join(', ')}.`, `You can sign in with: ${user.logins.map((way) => WAYS[way]).join(', ')}.`);
  $('addpassword').textContent = user.logins.includes('password') ? t('Passwort ändern', 'Change password') : t('Passwort festlegen', 'Set a password');
  $('addpasskey').hidden = !hasPasskeys();
  $('adddiscord').hidden = user.logins.includes('discord');
  $('leave').hidden = user.role === 'owner';
  await fill();
}

/** An invitation turns signing in into setting up an account. */
async function showInvited() {
  const { role, name } = await api('POST', 'invite/read', { invite });
  $('signin').hidden = false;
  $('heading').textContent = name ? t('Anmeldung neu einrichten', 'Set up signing in again') : t('Willkommen bei OpenPulse', 'Welcome to OpenPulse');
  $('lead').textContent = name
    ? t(`Wähle, wie du dich künftig als ${name} anmelden willst.`, `Choose how you want to sign in as ${name} from now on.`)
    : t(`Du bist als ${ROLES[role]} eingeladen. Wähle einen Namen und wie du dich anmelden willst. Der Name steht öffentlich bei deinen Charts.`, `You are invited as ${ROLES[role]}. Choose a name and how you want to sign in. The name is shown publicly with your charts.`);
  if (name) $('name').value = name;
  $('name').readOnly = !!name;
  $('secret').autocomplete = 'new-password';
  $('rule').hidden = false;
  $('how').hidden = true;
  $('submit').textContent = t('Mit Passwort weiter', 'Continue with a password');
}

async function entered() {
  invite = null;
  $('secret').value = $('newsecret').value = '';
  await show();
  await openDraft();
}

/** The playlist the app wants to publish; it waits until the person is signed in. */
async function openDraft() {
  const draft = fragment.get('draft');
  if (!draft || !user) return;
  fragment.delete('draft');
  history.replaceState(null, '', location.pathname);
  compose(await api('GET', `drafts/${encodeURIComponent(draft)}`));
}

$('password').addEventListener('submit', (event) => {
  event.preventDefault();
  run($('submit'), async () => {
    say(t('Einen Moment …', 'One moment …'));
    await (invite ? setPassword : signIn)($('name').value, $('secret').value, invite);
    history.replaceState(null, '', location.pathname);
    say('');
    await entered();
  });
});
on('passkey', async () => {
  if (invite && !$('name').reportValidity()) return;
  await (invite ? addPasskey($('name').value, invite) : usePasskey());
  history.replaceState(null, '', location.pathname);
  await entered();
});
on('discord', async () => {
  // Discord leads back to the plain page.
  if (fragment.get('draft')) sessionStorage.setItem('draft', fragment.get('draft'));
  useDiscord(invite);
});
on('new', async () => compose({}));
on('invite', () => showInvite({ role: 'partner' }, t('Schick diesen Link deinem Partner. Er gilt einmal und sieben Tage.', 'Send this link to your partner. It works once, for seven days.')));
on('inviteadmin', () => showInvite({ role: 'admin' }, t('Wer diesen Link öffnet, wird Admin: Er kann Partner einladen und löschen und alle Charts ändern. Der Link gilt einmal und sieben Tage.', 'Whoever opens this link becomes an admin: they can invite and delete partners and change all charts. It works once, for seven days.')));
on('copy', async () => {
  await navigator.clipboard.writeText($('invitelink').value);
  $('copy').textContent = t('Kopiert', 'Copied');
  setTimeout(() => { $('copy').textContent = t('Kopieren', 'Copy'); }, 2000);
});
on('addpassword', async () => {
  $('newpassword').hidden = !$('newpassword').hidden;
  if (!$('newpassword').hidden) $('newsecret').focus();
});
$('newpassword').addEventListener('submit', (event) => {
  event.preventDefault();
  run(event.submitter, async () => {
    await setPassword(user.name, $('newsecret').value);
    await entered();
    say(t('Passwort gespeichert. Auf anderen Geräten musst du dich neu anmelden.', 'Password saved. You have to sign in again on other devices.'));
  });
});
on('addpasskey', async () => {
  await addPasskey(user.name);
  await show();
  say(t('Du kannst dich jetzt mit diesem Gerät anmelden.', 'You can now sign in with this device.'));
});
on('adddiscord', async () => useDiscord());
on('signout', async () => {
  await api('POST', 'sign-out');
  await show();
});
on('leave', async () => {
  if (!await ask(t('Dein Konto mit allen deinen Charts löschen? Das lässt sich nicht rückgängig machen.', 'Delete your account with all your charts? This cannot be undone.'), t('Konto löschen', 'Delete account'))) return;
  await api('DELETE', `accounts/${user.id}`);
  await show();
});

$('passkey').hidden = !hasPasskeys();
if (sessionStorage.getItem('draft')) {
  fragment.set('draft', sessionStorage.getItem('draft'));
  sessionStorage.removeItem('draft');
}
try {
  if (invite) await showInvited();
  else await show();
  await openDraft();
} catch (error) {
  if (error.code === 'invite') {
    invite = null;
    history.replaceState(null, '', location.pathname);
    await show().catch(() => {});
  }
  say(error.message, true);
}
if (fragment.get('problem')) {
  say(explain(fragment.get('problem')), true);
  history.replaceState(null, '', location.pathname);
}
