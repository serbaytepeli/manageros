import { getRandomBytes } from 'expo-crypto';
import * as SecureStore from 'expo-secure-store';
import * as SQLite from 'expo-sqlite';
import { bytesToHex, hexToBytes } from '@noble/ciphers/utils.js';

import { decryptText, encryptText, NONCE_BYTES } from './cipher';

/**
 * Local, encrypted storage for unsent Smart Capture text and in-progress form drafts.
 * The 256-bit key is generated on first use and kept only in the Keychain (this device, when unlocked).
 * If SecureStore is unavailable, drafts are NOT stored rather than falling back to plaintext.
 */
const KEY_NAME = 'manageros.draftKey';
const SECURE_OPTS: SecureStore.SecureStoreOptions = { keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY };
const MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000;

let dbPromise: Promise<SQLite.SQLiteDatabase> | null = null;
let keyPromise: Promise<Uint8Array | null> | null = null;

function db(): Promise<SQLite.SQLiteDatabase> {
  if (!dbPromise) {
    dbPromise = (async () => {
      const conn = await SQLite.openDatabaseAsync('manageros-drafts.db');
      await conn.execAsync(
        'PRAGMA journal_mode = WAL; CREATE TABLE IF NOT EXISTS drafts (id TEXT PRIMARY KEY NOT NULL, payload TEXT NOT NULL, updated_at INTEGER NOT NULL);',
      );
      return conn;
    })();
  }
  return dbPromise;
}

async function key(): Promise<Uint8Array | null> {
  if (!keyPromise) {
    keyPromise = (async () => {
      try {
        const existing = await SecureStore.getItemAsync(KEY_NAME, SECURE_OPTS);
        if (existing) {
          return hexToBytes(existing);
        }
        const fresh = getRandomBytes(32);
        await SecureStore.setItemAsync(KEY_NAME, bytesToHex(fresh), SECURE_OPTS);
        return fresh;
      } catch {
        return null;
      }
    })();
  }
  return keyPromise;
}

export async function saveDraft(id: string, text: string): Promise<boolean> {
  const k = await key();
  if (!k) {
    return false;
  }
  const conn = await db();
  if (!text.trim()) {
    await conn.runAsync('DELETE FROM drafts WHERE id = ?', id);
    return true;
  }
  const payload = encryptText(k, text, id, getRandomBytes(NONCE_BYTES));
  await conn.runAsync('INSERT OR REPLACE INTO drafts (id, payload, updated_at) VALUES (?, ?, ?)', id, payload, Date.now());
  return true;
}

export async function loadDraft(id: string): Promise<string | null> {
  const k = await key();
  if (!k) {
    return null;
  }
  const conn = await db();
  const row = await conn.getFirstAsync<{ payload: string; updated_at: number }>(
    'SELECT payload, updated_at FROM drafts WHERE id = ?', id,
  );
  if (!row) {
    return null;
  }
  if (Date.now() - row.updated_at > MAX_AGE_MS) {
    await conn.runAsync('DELETE FROM drafts WHERE id = ?', id);
    return null;
  }
  try {
    return decryptText(k, row.payload, id);
  } catch {
    await conn.runAsync('DELETE FROM drafts WHERE id = ?', id);
    return null;
  }
}

export async function deleteDraft(id: string): Promise<void> {
  const conn = await db();
  await conn.runAsync('DELETE FROM drafts WHERE id = ?', id);
}

/** Removes all drafts and the key (used on sign-out, content erase and account deletion). */
export async function clearAllDrafts(): Promise<void> {
  const conn = await db();
  await conn.runAsync('DELETE FROM drafts');
  await SecureStore.deleteItemAsync(KEY_NAME, SECURE_OPTS);
  keyPromise = null;
}
