/** An answer the page explains to the user; see PROBLEMS in docs/account/api.js. */
export class Problem extends Error {
  constructor(code, status = 400) {
    super(code);
    this.status = status;
  }
}

export const MINUTE = 60 * 1000;
export const DAY = 24 * 60 * MINUTE;

const encoder = new TextEncoder();

export const toBase64 = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');

export function fromBase64(text) {
  if (typeof text !== 'string' || !/^[A-Za-z0-9_-]+$/.test(text)) throw new Problem('request');
  return Uint8Array.from(atob(text.replace(/-/g, '+').replace(/_/g, '/')), (letter) => letter.charCodeAt(0));
}

export const random = () => toBase64(crypto.getRandomValues(new Uint8Array(32)));
export const newId = () => toBase64(crypto.getRandomValues(new Uint8Array(12)));

/** What the database keeps of a session or an invitation, so that reading it opens no account. */
export const digest = async (text) => toBase64(await crypto.subtle.digest('SHA-256', encoder.encode(text)));

export function same(a, b) {
  let differ = a.length ^ b.length;
  for (let i = 0; i < Math.min(a.length, b.length); i++) differ |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return differ === 0;
}

export async function body(request, limit = 1024 * 1024) {
  const text = await request.text();
  if (text.length > limit) throw new Problem('large', 413);
  try {
    const data = JSON.parse(text);
    if (data && typeof data === 'object') return data;
  } catch { /* falls through */ }
  throw new Problem('request');
}

/** A line of text from somebody else: no control characters, no directional tricks, not endless. */
export const line = (value, length) => String(value ?? '').normalize('NFC').replace(/[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]/gu, ' ').replace(/\s+/g, ' ').trim().slice(0, length);

export const cookie = (request, name) => {
  const found = (request.headers.get('Cookie') || '').split(/;\s*/).find((part) => part.startsWith(`${name}=`));
  return found ? found.slice(name.length + 1) : null;
};
export const setCookie = (name, value, seconds) => `${name}=${value}; Path=/; Secure; HttpOnly; SameSite=Lax; Max-Age=${seconds}`;
