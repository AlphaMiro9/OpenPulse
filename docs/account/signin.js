// The three ways to sign in. Each function either signs in or, with an invitation or while signed in,
// sets that way up for an account.
import { api } from '../site.js';

const toBase64 = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const fromBase64 = (text) => Uint8Array.from(atob(text.replace(/-/g, '+').replace(/_/g, '/')), (letter) => letter.charCodeAt(0));
const tidy = (name) => name.normalize('NFC').replace(/\s+/g, ' ').trim();

/**
 * What our service gets instead of the password. The many rounds make guessing slow for anyone who
 * would get hold of the database; the name makes the same password look different for everybody.
 */
async function stretch(name, password) {
  const encoder = new TextEncoder();
  const key = await crypto.subtle.importKey('raw', encoder.encode(password.normalize('NFKC')), 'PBKDF2', false, ['deriveBits']);
  const salt = encoder.encode(`openpulse-app:${tidy(name).toLowerCase()}`);
  return toBase64(await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt, iterations: 600000 }, key, 256));
}

export const signIn = async (name, password) => api('POST', 'password/sign-in', { name: tidy(name), key: await stretch(name, password) });
export const setPassword = async (name, password, invite) => api('POST', 'password/set', { name: tidy(name), key: await stretch(name, password), invite });

export const hasPasskeys = () => !!window.PublicKeyCredential;

const challenge = async () => fromBase64((await api('POST', 'passkey/challenge')).challenge);

export async function usePasskey() {
  const { rawId, response } = await navigator.credentials.get({ publicKey: { challenge: await challenge(), userVerification: 'required' } });
  return api('POST', 'passkey/sign-in', {
    id: toBase64(rawId), client: toBase64(response.clientDataJSON), data: toBase64(response.authenticatorData), signature: toBase64(response.signature),
  });
}

export async function addPasskey(name, invite) {
  const shown = tidy(name);
  const { rawId, response } = await navigator.credentials.create({
    publicKey: {
      challenge: await challenge(),
      rp: { name: 'OpenPulse' },
      user: { id: crypto.getRandomValues(new Uint8Array(16)), name: shown, displayName: shown },
      pubKeyCredParams: [{ type: 'public-key', alg: -7 }, { type: 'public-key', alg: -257 }],
      authenticatorSelection: { residentKey: 'required', userVerification: 'required' },
    },
  });
  return api('POST', 'passkey/add', {
    invite, name: shown, id: toBase64(rawId), key: toBase64(response.getPublicKey()), algorithm: response.getPublicKeyAlgorithm(),
    client: toBase64(response.clientDataJSON), data: toBase64(response.getAuthenticatorData()),
  });
}

export const useDiscord = (invite) => { location.href = `/api/discord/start${invite ? `?invite=${invite}` : ''}`; };
