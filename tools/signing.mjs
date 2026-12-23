// Signs files the way installed launchers check them, and checks them the same way.
//
// The key comes from TAURI_SIGNING_PRIVATE_KEY and TAURI_SIGNING_PRIVATE_KEY_PASSWORD.

import { execFileSync } from 'node:child_process'
import { createHash, createPublicKey, verify } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

export const TAURI = fileURLToPath(new URL('../launcher/node_modules/@tauri-apps/cli/tauri.js', import.meta.url))

/** Writes `<file>.sig`. A launcher refuses an update whose signature doesn't name the version it says it is. */
export function sign(file, version) {
  const args = [TAURI, 'signer', 'sign', ...(version ? ['--app-version', version] : []), file]
  execFileSync(process.execPath, args, { stdio: ['ignore', 'ignore', 'inherit'] })
}

// Minisign's text files, which Tauri wraps in base64 once more.
const lines = (text) => Buffer.from(text.trim(), 'base64').toString('utf8').trim().split('\n').map((line) => line.trim())

/** Throws unless `signature` is a good one of `data` by the key whose public half is given, for that version. */
export function check(name, data, signature, publicKey, version) {
  const key = Buffer.from(lines(publicKey).at(-1), 'base64')
  const [, main, comment, whole] = lines(signature)
  const parts = Buffer.from(main ?? '', 'base64')
  if (key.length !== 42 || parts.length !== 74) throw new Error(`${name}: the signature or the public key is damaged`)
  if (!parts.subarray(2, 10).equals(key.subarray(2, 10))) {
    throw new Error(`${name} was signed with another key than GOOSEIFY_UPDATE_PUBLIC_KEY, so launchers would refuse it`)
  }
  const spki = Buffer.concat([Buffer.from('302a300506032b6570032100', 'hex'), key.subarray(10)])
  const ed25519 = createPublicKey({ key: spki, format: 'der', type: 'spki' })
  const said = comment.replace(/^trusted comment: /, '')
  const good =
    verify(null, createHash('blake2b512').update(data).digest(), ed25519, parts.subarray(10)) &&
    verify(null, Buffer.concat([parts.subarray(10), Buffer.from(said)]), ed25519, Buffer.from(whole, 'base64'))
  if (!good) throw new Error(`${name} doesn't match its signature`)
  const signed = said.split('\t').find((field) => field.startsWith('version:'))?.slice('version:'.length)
  if (version && signed !== version) throw new Error(`${name} was signed for ${signed ?? 'no version'}, not ${version}`)
}

export const checkFile = (file, publicKey, version) =>
  check(file, readFileSync(file), readFileSync(`${file}.sig`, 'utf8'), publicKey, version)
