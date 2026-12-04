import { randomBytes } from 'crypto';

import { decryptText, encryptText } from '../drafts/cipher';

const key = new Uint8Array(randomBytes(32));
const nonce = () => new Uint8Array(randomBytes(12));

describe('draft cipher', () => {
  it('round-trips Turkish text', () => {
    const text = 'Ayşe müşteri sunumunu çok iyi yönetti. Çarşamba’ya kadar ölçümleri iste.';
    const env = encryptText(key, text, 'smart-capture', nonce());
    expect(env.startsWith('v1:')).toBe(true);
    expect(env).not.toContain('Ayşe');
    expect(decryptText(key, env, 'smart-capture')).toBe(text);
  });

  it('uses a fresh nonce for every encryption', () => {
    expect(encryptText(key, 'same', 'id', nonce())).not.toBe(encryptText(key, 'same', 'id', nonce()));
  });

  it('rejects ciphertext bound to another record id', () => {
    const env = encryptText(key, 'secret', 'draft-a', nonce());
    expect(() => decryptText(key, env, 'draft-b')).toThrow();
  });

  it('rejects tampered ciphertext', () => {
    const env = encryptText(key, 'secret', 'id', nonce());
    const last = env.slice(-1) === '0' ? '1' : '0';
    expect(() => decryptText(key, env.slice(0, -1) + last, 'id')).toThrow();
  });

  it('rejects the wrong key and malformed envelopes', () => {
    const env = encryptText(key, 'secret', 'id', nonce());
    expect(() => decryptText(new Uint8Array(randomBytes(32)), env, 'id')).toThrow();
    expect(() => decryptText(key, 'v0:aa:bb', 'id')).toThrow('Unsupported draft envelope');
  });

  it('validates key and nonce sizes', () => {
    expect(() => encryptText(new Uint8Array(16), 'x', 'id', nonce())).toThrow('256 bits');
    expect(() => encryptText(key, 'x', 'id', new Uint8Array(8))).toThrow('96 bits');
  });
});
