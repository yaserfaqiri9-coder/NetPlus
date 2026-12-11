import { createHash, createHmac, randomBytes, timingSafeEqual } from 'node:crypto';

export const token = () => randomBytes(32).toString('base64url');
export const digest = value => createHash('sha256').update(value).digest('hex');
export const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
export function safeEqual(a, b) {
  const x = Buffer.from(String(a)); const y = Buffer.from(String(b));
  return x.length === y.length && timingSafeEqual(x, y);
}
export function base32(bytes) {
  let bits = ''; for (const byte of bytes) bits += byte.toString(2).padStart(8, '0');
  return bits.match(/.{1,5}/g).map(x => 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'[parseInt(x.padEnd(5, '0'), 2)]).join('');
}
export function totp(secret, step = Math.floor(Date.now() / 30000)) {
  let bits = ''; for (const c of secret.replace(/=+$/, '').toUpperCase()) {
    const v = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'.indexOf(c); if (v < 0) throw new Error('Invalid TOTP secret');
    bits += v.toString(2).padStart(5, '0');
  }
  const bytes = Buffer.from((bits.match(/.{8}/g) || []).map(x => parseInt(x, 2)));
  const counter = Buffer.alloc(8); counter.writeBigUInt64BE(BigInt(step));
  const h = createHmac('sha1', bytes).update(counter).digest(); const p = h[19] & 15;
  return String((h.readUInt32BE(p) & 0x7fffffff) % 1000000).padStart(6, '0');
}
export function verifyTotp(secret, code, now = Date.now()) {
  if (!/^[0-9]{6}$/.test(code)) return null;
  const step = Math.floor(now / 30000);
  for (const offset of [0, -1, 1]) if (safeEqual(totp(secret, step + offset), code)) return step + offset;
  return null;
}
export class ApiError extends Error {
  constructor(status, code) { super(code); this.status = status; this.code = code; }
}
export const assert = (condition, status = 400, code = 'invalid_request') => { if (!condition) throw new ApiError(status, code); };
export function boundedInteger(value, max = 500, fallback = max) {
  if (value === undefined) return fallback;
  assert(/^\d+$/.test(String(value))); const result = Number(value);
  assert(Number.isSafeInteger(result) && result <= max); return result;
}
export function mediaPath(bucket, name) {
  assert(['receipts', 'catalog-media', 'netplus-payment-media'].includes(bucket));
  const patterns = {
    receipts: /^[0-9a-f-]{36}\/[A-Za-z0-9_-]{1,100}\.(jpg|jpeg|png|webp|pdf)$/i,
    'catalog-media': /^np_media_[a-f0-9]{32}\.jpg$/,
    'netplus-payment-media': /^payment\/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\.(jpg|png|webp)$/,
  };
  assert(patterns[bucket].test(name), 400, 'invalid_object_path');
  return `${bucket}/${name}`;
}

export const digits = value => value.replace(/[۰-۹٠-٩]/g, c => String(c.charCodeAt(0) & 15));
export function mobile(value) {
  if (typeof value !== 'string' || value.length > 64) return null;
  const match = /^(?:(?:\+|00)?93)?0?(7[0-9]{8})$/.exec(
    digits(value).replace(/[\s().\u200e\u200f\u2010-\u2015-]/gu, ''));
  return match ? '+93' + match[1] : null;
}
export function validPassword(value) {
  return typeof value === 'string' && [...value].length >= 6 && Buffer.byteLength(value) <= 72;
}
