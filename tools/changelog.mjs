#!/usr/bin/env node
// Tells our Discord server what changed. GitHub runs it after a push to main, and after publishing a release.
//
// The address to post to is the secret DISCORD_CHANGELOG_WEBHOOK, made by tools/discord.mjs. Without it, this does
// nothing. Anyone who has the address can post there, so it's never printed.

import { readFileSync } from 'node:fs'
import { setTimeout as wait } from 'node:timers/promises'

const { DISCORD_CHANGELOG_WEBHOOK: hook, GITHUB_EVENT_PATH, GITHUB_REF = '', GITHUB_REPOSITORY } = process.env
const REPO = `https://github.com/${GITHUB_REPOSITORY}`
const MOST = 15

/** A commit's title could hold anything, so it's shown as it was typed. */
const plain = (text) => text.replace(/[\\`*_~|<>[\]()#@]/g, '\\$&')
const short = (text, most) => (text.length > most ? `${text.slice(0, most - 1).trimEnd()}…` : text)

function pushed() {
  const { commits = [], compare } = JSON.parse(readFileSync(GITHUB_EVENT_PATH, 'utf8'))
  const titles = commits.map((c) => ({ url: c.url, title: c.message.split('\n')[0].trim() })).filter((c) => !c.title.startsWith('Merge '))
  if (titles.length === 0) return null
  const lines = titles.slice(0, MOST).map((c) => `- [${plain(short(c.title, 120))}](${c.url})`)
  if (titles.length > MOST) lines.push(`- And ${titles.length - MOST} more`)
  return { title: titles.length === 1 ? '1 change' : `${titles.length} changes`, url: compare, description: lines.join('\n') }
}

function released(tag) {
  const notes = readFileSync(new URL(`../docs/releases/${tag}.md`, import.meta.url), 'utf8').trim()
  return { title: `Gooseify ${tag.slice(1)} is out`, url: `${REPO}/releases/tag/${tag}`, description: short(notes, 4000) }
}

const embed = GITHUB_REF.startsWith('refs/tags/v') ? released(GITHUB_REF.slice('refs/tags/'.length)) : pushed()
if (!hook || !embed) {
  console.log(hook ? 'Nothing to tell' : 'DISCORD_CHANGELOG_WEBHOOK is not set, so nobody was told')
  process.exit()
}
for (let tries = 0; ; tries++) {
  const reply = await fetch(hook, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ embeds: [{ ...embed, color: 0x6cb4ff }], allowed_mentions: { parse: [] } }),
  }).catch(() => ({ ok: false, status: 0 }))
  if (reply.ok) break
  if (tries === 3) throw new Error(`Discord answered ${reply.status}`)
  await wait(2000 * (tries + 1))
}
console.log(`Told Discord: ${embed.title}`)
