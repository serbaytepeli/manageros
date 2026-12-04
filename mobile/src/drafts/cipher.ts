import { gcm } from '@noble/ciphers/aes.js';
import { bytesToHex, bytesToUtf8, hexToBytes, utf8ToBytes } from '@noble/ciphers/utils.js';

const NONCE_BYTES = 12;
const VERSION = 'v1';

/** AES-256-GCM envelope: "v1:<nonce hex>:<ciphertext+tag hex>". AAD binds the ciphertext to its record id. */
export function encryptText(key: Uint8Array, plaintext: string, aad: string, nonce: Uint8Array): string {
  if (key.length !== 32) {
    throw new Error('Draft key must be 256 bits');
  }
  if (nonce.length !== NONCE_BYTES) {
    throw new Error('Nonce must be 96 bits');
  }
  const ct = gcm(key, nonce, utf8ToBytes(aad)).encrypt(utf8ToBytes(plaintext));
  return `${VERSION}:${bytesToHex(nonce)}:${bytesToHex(ct)}`;
}

export function decryptText(key: Uint8Array, envelope: string, aad: string): string {
  const [version, nonceHex, ctHex] = envelope.split(':');
  if (version !== VERSION || !nonceHex || !ctHex) {
    throw new Error('Unsupported draft envelope');
  }
  const pt = gcm(key, hexToBytes(nonceHex), utf8ToBytes(aad)).decrypt(hexToBytes(ctHex));
  return bytesToUtf8(pt);
}

export { NONCE_BYTES };
