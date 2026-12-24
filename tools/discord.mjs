#!/usr/bin/env node
// Gooseify's Discord server, written down, and the means to make the real one match through our bot.
//
//   node tools/discord.mjs look     what is there now
//   node tools/discord.mjs plan     what apply would change
//   node tools/discord.mjs apply
//   node tools/discord.mjs hook     the address GitHub posts changes to, for piping into the repository's secrets
//
// Run it as often as you like: it only adds and corrects what is listed below, and never deletes anything. The bot's
// token comes from this Mac's keychain and is never printed. To put it there, without it ending up in a file:
//
//   security add-generic-password -U -s gooseify-discord-bot -a bot -w

import { execFileSync } from 'node:child_process'
import { readFileSync } from 'node:fs'
import { setTimeout as wait } from 'node:timers/promises'

const SITE = 'https://g0osey99.github.io/Gooseify/'
const CODE = 'https://github.com/G0Osey99/Gooseify'

// --- The server ---

const P = Object.fromEntries(Object.entries({
  KICK_MEMBERS: 1, BAN_MEMBERS: 2, ADMINISTRATOR: 3, ADD_REACTIONS: 6, VIEW_AUDIT_LOG: 7, VIEW_CHANNEL: 10, SEND_MESSAGES: 11,
  MANAGE_MESSAGES: 13, MENTION_EVERYONE: 17, MANAGE_NICKNAMES: 27, MANAGE_THREADS: 34, CREATE_PUBLIC_THREADS: 35,
  CREATE_PRIVATE_THREADS: 36, SEND_MESSAGES_IN_THREADS: 38, MODERATE_MEMBERS: 40, PIN_MESSAGES: 51,
}).map(([name, bit]) => [name, 1n << BigInt(bit)]))
const all = (...names) => names.reduce((sum, name) => sum | P[name], 0n)

const TEXT = 0, VOICE = 2, CATEGORY = 4, NEWS = 5, FORUM = 15
const TALK = all('SEND_MESSAGES', 'CREATE_PUBLIC_THREADS', 'CREATE_PRIVATE_THREADS', 'SEND_MESSAGES_IN_THREADS')

const TEAM = {
  name: 'Team',
  colors: { primary_color: 0x6cb4ff },
  hoist: true,
  permissions: all('KICK_MEMBERS', 'BAN_MEMBERS', 'VIEW_AUDIT_LOG', 'MANAGE_MESSAGES', 'MANAGE_NICKNAMES', 'MANAGE_THREADS', 'MODERATE_MEMBERS', 'PIN_MESSAGES'),
}
/** What nobody but the team gets. */
const NOT_FOR_EVERYONE = all('MENTION_EVERYONE', 'CREATE_PRIVATE_THREADS')

// was: the name Discord gives it in a new server, which is then renamed instead of left over.
// quiet: only the team writes. hidden: only the team sees it.
const CHANNELS = [
  { name: 'Start here', type: CATEGORY },
  { name: 'welcome', type: TEXT, in: 'Start here', quiet: true, topic: 'What Gooseify is, where to get it and how we behave' },
  { name: 'news', type: NEWS, in: 'Start here', quiet: true, topic: "New versions and what's in them. Follow this channel to get them in your own server" },
  { name: 'changelogs', type: TEXT, in: 'Start here', quiet: true, topic: 'Every change to Gooseify as it lands, posted by GitHub' },
  { name: 'Community', type: CATEGORY, was: 'Text Channels' },
  { name: 'general', type: TEXT, in: 'Community', topic: 'Gooseify, Hypixel and everything around it' },
  { name: 'setups', type: TEXT, in: 'Community', topic: 'Your HUD, your crosshair, your profile. Copy a profile in the menu under Profiles and paste it here' },
  { name: 'find-a-game', type: TEXT, in: 'Community', topic: 'Looking for a party? Say which game, your region and how serious it is', slow: 30 },
  { name: 'Gooseify', type: CATEGORY },
  {
    name: 'help', type: FORUM, in: 'Gooseify', tagged: true,
    topic: "Something doesn't work, or you can't find it? Start a post.\n\nSay which version you have (it's in the launcher under Settings, Updates), whether you're on Windows or a Mac, and what you did just before. A screenshot helps. If the game crashed, add the log.\n\n**Never post an API key or a sign-in code.** Nobody from Gooseify will ask you for one.",
    tags: [['Question', '❓'], ['Bug', '🐛'], ['Launcher', '🚀'], ['In game', '🎮'], ['Windows', '🪟'], ['Mac', '🍎'], ['Solved', '✅', true]],
  },
  {
    name: 'suggestions', type: FORUM, in: 'Gooseify', tagged: true, vote: '👍',
    topic: "One idea in each post, so people can vote on it with 👍. Look whether it's there already first.\n\nSay what you'd use it for, not only what it should look like. We can't add what Hypixel's rules forbid: anything that plays for you or shows what the game hides.",
    tags: [['Mod', '🧩'], ['HUD', '📊'], ['Hypixel stats', '🏆'], ['Launcher', '🚀'], ['Website', '🌐'], ['Planned', '📌', true], ['Added', '✅', true], ['Not planned', '🚫', true]],
  },
  { name: 'Voice', type: CATEGORY, was: 'Voice Channels' },
  { name: 'Lounge', type: VOICE, in: 'Voice', was: 'General' },
  { name: 'Bed Wars', type: VOICE, in: 'Voice', limit: 4 },
  { name: 'Bed Wars 2', type: VOICE, in: 'Voice', limit: 4 },
  { name: 'Duels', type: VOICE, in: 'Voice', limit: 4 },
  { name: 'Team', type: CATEGORY, hidden: true },
  { name: 'team', type: TEXT, in: 'Team', hidden: true, topic: 'Only the team sees this' },
  { name: 'mod-log', type: TEXT, in: 'Team', hidden: true, topic: 'What AutoMod stopped, and notices from Discord' },
]

const welcome = (to) => `# Welcome to Gooseify
A free Minecraft 1.8.9 client for Hypixel and PvP, on Windows and macOS. Everything we wrote is open source.

**Download** <${SITE}>
**Source code** <${CODE}>
Those are the only two places it comes from. If someone sends you Gooseify as a file, it isn't ours.

## Where things go
${to('news')} New versions
${to('changelogs')} Every change as it lands
${to('help')} Questions and bugs
${to('suggestions')} Ideas, and voting on them
${to('setups')} HUDs, crosshairs and profiles to copy
${to('find-a-game')} People to play with

## Rules
**1.** Be decent. No harassment, slurs or hate.
**2.** No cheats. Don't ask for them, share them or explain them, and that includes macros and ways around Hypixel's rules.
**3.** Keep keys and codes to yourself. Nobody from Gooseify will ask for your API key, password or sign-in code.
**4.** No advertising, and no invites to other servers.
**5.** Keep it fit for everyone who plays Minecraft.

-# Not affiliated with or endorsed by Hypixel, Mojang or Microsoft.`

/** Pinned at the top of #help. The website's own list, site/data/faq.json, is longer. */
const FAQ = {
  in: 'help', tag: 'Question', name: 'Common questions, answered',
  text: (to) => `**Where do I get a Hypixel API key?**
Only player stats need one. Sign in at <https://developer.hypixel.net> and make a key. In the game, press Right Shift, open Stats and paste it. Does it say "Refused this key" later? It has probably run out, so make a new one. Urchin's tags need a key of their own, from <https://urchin.gg>.
**Never post a key here.** Nobody from Gooseify will ask for it.

**How do I open the menu?**
Press Right Shift, or Escape and then Mods and HUDs. To use another key, look in that menu under Settings, Controls.

**Why does my computer warn me about Gooseify?**
It isn't signed, because the certificates cost money every year. On Windows, press More info, then Run anyway. On a Mac, open System Settings, Privacy & Security and press Open Anyway. Only download it from <${SITE}>.

**Can I get banned for using it?**
Hypixel says every mod is at your own risk, so nobody can promise you won't. Gooseify plays nothing for you and shows nothing the game hides. Freelook switches itself off on Hypixel, which forbids it.

**Can I bring my settings from another client?**
Yes, in the launcher under Settings, Import. It copies your options, keys, servers and resource packs.

**Can I add my own mods?**
Yes, mods for Fabric or Ornithe on 1.8.9, on the launcher's Mods page. Forge mods don't work.

**How do I share my HUDs?**
In the menu under Profiles, press the copy button and paste it in ${to('setups')}. To use someone's, copy it and press Import there.

**The game crashed. What now?**
Press Copy report in the launcher and paste it in a new post here. It has no tokens, user name or chat in it.

More answers: <${SITE}faq/>`,
}

const WELCOME_SCREEN = {
  description: 'A free Minecraft 1.8.9 client for Hypixel and PvP, on Windows and macOS',
  channels: [['welcome', 'Where to get it, and the rules', '👋'], ['news', 'New versions', '📣'], ['help', 'Questions and bugs', '❓'], ['suggestions', 'Ideas to vote on', '💡'], ['setups', 'HUDs and profiles to copy', '🎨']],
}

const FILTERS = [
  { name: 'Invites to other servers', trigger_type: 1, trigger_metadata: { keyword_filter: ['*discord.gg/*', '*discord.com/invite/*', '*discordapp.com/invite/*'] }, say: "Invites to other servers aren't allowed here" },
  { name: 'Slurs and sexual content', trigger_type: 4, trigger_metadata: { presets: [2, 3] }, say: 'Please keep it decent' },
  { name: 'Spam', trigger_type: 3 },
  { name: 'Too many mentions', trigger_type: 5, trigger_metadata: { mention_total_limit: 5 } },
]

// --- Talking to Discord ---

// A stand-in for tests, on this computer only, so the token can't be sent anywhere else.
const test = process.env.DISCORD_TEST_PORT
const API = test ? `http://127.0.0.1:${Number(test)}` : 'https://discord.com/api/v10'
const token = test ? 'test' : keychain()

function keychain() {
  try {
    return execFileSync('security', ['find-generic-password', '-s', 'gooseify-discord-bot', '-a', 'bot', '-w'], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim()
  } catch {
    stop("There's no bot token in the keychain. Put it there with:\n  security add-generic-password -U -s gooseify-discord-bot -a bot -w")
  }
}

const icon = () => `data:image/png;base64,${readFileSync(new URL('../assets/icon/discord.png', import.meta.url)).toString('base64')}`

function stop(why) {
  console.error(why)
  process.exit(1)
}

async function call(method, path, body) {
  while (true) {
    const reply = await fetch(API + path, {
      method,
      headers: { authorization: `Bot ${token}`, 'user-agent': `DiscordBot (${CODE}, 1)`, ...(body && { 'content-type': 'application/json' }) },
      body: body && JSON.stringify(body, (_, value) => (typeof value === 'bigint' ? value.toString() : value)),
    })
    const said = reply.status === 204 ? null : await reply.json().catch(() => null)
    if (reply.status === 429) {
      await wait((said?.retry_after ?? 1) * 1000 + 100)
      continue
    }
    if (!reply.ok) throw new Error(`${method} ${path}: ${reply.status} ${JSON.stringify(said)}`)
    return said
  }
}

// --- Making it match ---

const [job = 'look'] = process.argv.slice(2)
if (!['look', 'plan', 'apply', 'hook'].includes(job)) stop('Say look, plan, apply or hook')
let changes = 0

/** Says what it's about to do, and does it only for apply. In a plan, what would be made gets a made-up id. */
async function change(what, method, path, body) {
  changes++
  console.log(`${job === 'apply' ? '  ' : '  would '}${what}`)
  return job === 'apply' ? call(method, path, body) : { id: `(${what})`, ...body }
}

/** The fields of want that aren't so yet. Discord adds fields of its own to what it's given, which don't count. */
const differs = (want, have) => (want && typeof want === 'object'
  ? !have || (Array.isArray(want) && want.length !== have.length) || Object.entries(want).some(([k, v]) => differs(v, have[k]))
  : String(want ?? '') !== String(have ?? ''))
const missing = (want, have) => Object.fromEntries(Object.entries(want).filter(([k, v]) => differs(v, have[k])))
const some = (o) => Object.keys(o).length > 0

const me = await call('GET', '/users/@me')
const guilds = await call('GET', '/users/@me/guilds')
if (guilds.length !== 1) stop(`The bot is in ${guilds.length} servers, and this is for exactly one: ${guilds.map((g) => g.name).join(', ')}`)
const id = guilds[0].id
const guild = await call('GET', `/guilds/${id}`)
let channels = await call('GET', `/guilds/${id}/channels`)
const roles = await call('GET', `/guilds/${id}/roles`)
const member = await call('GET', `/guilds/${id}/members/${me.id}`)
const admin = roles.some((r) => (member.roles.includes(r.id) || r.id === id) && BigInt(r.permissions) & P.ADMINISTRATOR)

if (job === 'look') {
  const kinds = { 0: 'text', 2: 'voice', 4: 'category', 5: 'news', 13: 'stage', 15: 'forum', 16: 'media' }
  console.log(`${guild.name} (${id})\nBot: ${me.username}, ${admin ? 'administrator' : 'NOT an administrator'}`)
  console.log(`Community: ${guild.features.includes('COMMUNITY')}  verification ${guild.verification_level}  notifications ${guild.default_message_notifications}  filter ${guild.explicit_content_filter}  icon ${guild.icon ? 'yes' : 'no'}`)
  console.log(`Roles: ${roles.sort((a, b) => b.position - a.position).map((r) => r.name + (r.managed ? ' (bot)' : '')).join(', ')}`)
  const order = (list) => list.sort((a, b) => (a.type === VOICE) - (b.type === VOICE) || a.position - b.position)
  const line = (c) => `${c.name} (${kinds[c.type] ?? c.type})${c.topic ? `  ${c.topic.split('\n')[0].slice(0, 80)}` : ''}`
  for (const top of order(channels.filter((c) => !c.parent_id))) {
    console.log(line(top))
    for (const c of order(channels.filter((x) => x.parent_id === top.id))) console.log(`  ${line(c)}`)
  }
  process.exit()
}
if (!admin) stop('The bot has to be an administrator for this. Discord asks for that to turn on Community.')

if (job === 'hook') {
  // Whoever has this address can post in the channel, so it goes from here to GitHub without being shown.
  if (process.stdout.isTTY) stop('Pipe this into:  gh secret set DISCORD_CHANGELOG_WEBHOOK --repo G0Osey99/Gooseify')
  const into = channels.find((c) => c.name === 'changelogs') ?? stop('There is no #changelogs yet. Run apply first')
  const hooks = await call('GET', `/channels/${into.id}/webhooks`)
  const hook = hooks.find((h) => h.user?.id === me.id && h.token)
    ?? (await call('POST', `/channels/${into.id}/webhooks`, { name: 'Gooseify', avatar: icon() }))
  process.stdout.write(`https://discord.com/api/webhooks/${hook.id}/${hook.token}`)
  process.exit()
}

console.log('Roles')
const everyone = roles.find((r) => r.id === id)
if (BigInt(everyone.permissions) & NOT_FOR_EVERYONE) {
  await change("take @everyone pings and private threads from everyone but the team", 'PATCH', `/guilds/${id}/roles/${id}`, { permissions: BigInt(everyone.permissions) & ~NOT_FOR_EVERYONE })
}
let team = roles.find((r) => r.name === TEAM.name && !r.managed)
if (!team) team = await change('make the role Team', 'POST', `/guilds/${id}/roles`, TEAM)
else if (some(missing(TEAM, team))) await change(`correct the role Team: ${Object.keys(missing(TEAM, team))}`, 'PATCH', `/guilds/${id}/roles/${team.id}`, missing(TEAM, team))

/** Who may do what in a channel. The bot is named too, so it still gets in once it's no longer an administrator. */
function overwrites(c) {
  if (!c.quiet && !c.hidden) return []
  const closed = c.hidden ? P.VIEW_CHANNEL : TALK, open = c.hidden ? P.VIEW_CHANNEL : P.SEND_MESSAGES
  return [
    { id, type: 0, allow: 0n, deny: closed },
    { id: team.id, type: 0, allow: open, deny: 0n },
    { id: me.id, type: 1, allow: P.VIEW_CHANNEL | P.SEND_MESSAGES, deny: 0n },
  ]
}

const found = (c) => {
  const kind = (x) => x.type === c.type || (c.type === NEWS && x.type === TEXT) || (c.type === TEXT && x.type === NEWS)
  return channels.find((x) => kind(x) && x.name === c.name) ?? (c.was && channels.find((x) => kind(x) && x.name === c.was))
}
const ids = {}
const key = (c) => `${c.type === CATEGORY ? 'category ' : ''}${c.name}`

async function channel(c, type = c.type) {
  const want = { name: c.name, type }
  if (c.in) want.parent_id = ids[`category ${c.in}`]
  if (c.topic) want.topic = c.topic
  if (c.slow) want.rate_limit_per_user = c.slow
  if (c.limit) want.user_limit = c.limit
  if (c.vote) want.default_reaction_emoji = { emoji_id: null, emoji_name: c.vote }
  if (type === FORUM) {
    want.available_tags = c.tags.map(([name, emoji, team]) => ({ name, moderated: Boolean(team), emoji_id: null, emoji_name: emoji }))
    want.flags = c.tagged ? 1 << 4 : 0
  }
  const rules = overwrites(c)
  const have = found(c)
  if (!have) {
    const made = await change(`make ${c.type === CATEGORY ? 'the category ' : c.type === VOICE ? 'the voice channel ' : '#'}${c.name}`, 'POST', `/guilds/${id}/channels`, { ...want, permission_overwrites: rules })
    channels.push(made)
    // Discord leaves some of it out when it makes a channel, such as asking for a tag.
    return channel(c, type)
  }
  ids[key(c)] = have.id
  const wrong = missing(want, have)
  if (wrong.type !== undefined && (have.type === NEWS || type === have.type)) delete wrong.type
  // A tag keeps its id, or posts lose it.
  if (wrong.available_tags) wrong.available_tags = want.available_tags.map((t) => ({ ...t, id: have.available_tags?.find((h) => h.name === t.name)?.id }))
  const lacks = rules.filter((r) => differs(r, have.permission_overwrites?.find((o) => o.id === r.id)))
  if (lacks.length) wrong.permission_overwrites = [...(have.permission_overwrites ?? []).filter((o) => !rules.some((r) => r.id === o.id)), ...rules]
  if (some(wrong)) Object.assign(have, await change(`correct ${have.name}: ${Object.keys(wrong).join(', ')}`, 'PATCH', `/channels/${have.id}`, wrong), { id: have.id })
}

// Community needs two text channels to exist, and the news and forum channels need Community.
const community = guild.features.includes('COMMUNITY')
const first = ['Start here', 'welcome', 'Team', 'mod-log']
console.log('Channels')
if (!community) for (const c of CHANNELS.filter((x) => first.includes(x.name))) await channel(c)

const settings = {
  verification_level: 2,
  default_message_notifications: 1,
  explicit_content_filter: 2,
  rules_channel_id: ids.welcome ?? found(CHANNELS.find((c) => c.name === 'welcome'))?.id,
  public_updates_channel_id: ids['mod-log'] ?? found(CHANNELS.find((c) => c.name === 'mod-log'))?.id,
}
const wrong = missing(settings, guild)
if (!community) Object.assign(wrong, settings, { features: [...guild.features, 'COMMUNITY'] })
if (!guild.icon) wrong.icon = icon()
if (some(wrong)) await change(`set the server's ${Object.keys(wrong).join(', ')}`, 'PATCH', `/guilds/${id}`, wrong)

for (const c of CHANNELS) await channel(c)

// Categories in our order, and channels in theirs. What isn't ours goes after.
const places = CHANNELS.map((c, i) => ({ id: ids[key(c)], position: i }))
const last = {}
const jumbled = places.some(({ id }) => {
  const c = channels.find((x) => x.id === id), among = `${c.parent_id} ${c.type === VOICE}`
  const early = (c.position ?? -1) <= (last[among] ?? -2)
  last[among] = c.position ?? -1
  return early
})
if (jumbled) await change('put the channels in order', 'PATCH', `/guilds/${id}/channels`, places)

console.log('Welcome')
const to = (name) => `<#${ids[name]}>`
const text = welcome(to)
if (text.length > 2000) stop(`The welcome message is ${text.length} characters, and 2000 fit`)
const said = job === 'apply' || !ids.welcome.startsWith('(') ? (await call('GET', `/channels/${ids.welcome}/messages?limit=50`)).findLast((m) => m.author.id === me.id) : null
if (!said) await change('write the welcome message', 'POST', `/channels/${ids.welcome}/messages`, { content: text, flags: 4, allowed_mentions: { parse: [] } })
else if (said.content !== text) await change('correct the welcome message', 'PATCH', `/channels/${ids.welcome}/messages/${said.id}`, { content: text, allowed_mentions: { parse: [] } })

console.log('Questions')
const PINNED = 1 << 1
const answers = FAQ.text(to)
if (answers.length > 2000) stop(`The answers are ${answers.length} characters, and 2000 fit`)
const forum = channels.find((c) => c.id === ids[FAQ.in])
const ours = (list) => list.threads.find((t) => t.parent_id === forum.id && t.owner_id === me.id && t.name === FAQ.name)
let post = null
if (!forum.id.startsWith('(')) post = ours(await call('GET', `/guilds/${id}/threads/active`)) ?? ours(await call('GET', `/channels/${forum.id}/threads/archived/public`))
if (!post) {
  const tag = forum.available_tags?.find((t) => t.name === FAQ.tag)?.id
  post = await change(`post "${FAQ.name}" in #${FAQ.in}`, 'POST', `/channels/${forum.id}/threads`, {
    name: FAQ.name, auto_archive_duration: 10080, applied_tags: tag ? [tag] : [], message: { content: answers, flags: 4, allowed_mentions: { parse: [] } },
  })
} else {
  // The first message of a post has the post's own id.
  const first = await call('GET', `/channels/${post.id}/messages/${post.id}`)
  if (post.thread_metadata?.archived) await change('open the answers again', 'PATCH', `/channels/${post.id}`, { archived: false })
  if (first.content !== answers) await change('correct the answers', 'PATCH', `/channels/${post.id}/messages/${post.id}`, { content: answers, allowed_mentions: { parse: [] } })
}
// Nobody but the team answers in it: a question there would be missed.
if (!((post.flags ?? 0) & PINNED) || !post.thread_metadata?.locked) await change('pin and lock the answers', 'PATCH', `/channels/${post.id}`, { flags: (post.flags ?? 0) | PINNED, locked: true })

const screen = community || job === 'apply' ? await call('GET', `/guilds/${id}/welcome-screen`).catch(() => null) : null
const wantScreen = { description: WELCOME_SCREEN.description, welcome_channels: WELCOME_SCREEN.channels.map(([name, description, emoji_name]) => ({ channel_id: ids[name], description, emoji_id: null, emoji_name })) }
if (differs(wantScreen, screen)) await change('set the welcome screen', 'PATCH', `/guilds/${id}/welcome-screen`, { enabled: true, ...wantScreen })

console.log('AutoMod')
// A rule older than the server is Discord's own example. It's listed, but there's nothing to change until one is made.
const filters = (await call('GET', `/guilds/${id}/auto-moderation/rules`)).filter((f) => BigInt(f.id) > BigInt(id))
for (const { say, ...filter } of FILTERS) {
  const want = {
    ...filter,
    event_type: 1,
    enabled: true,
    exempt_roles: [team.id],
    actions: [{ type: 1, ...(say && { metadata: { custom_message: say } }) }, { type: 2, metadata: { channel_id: ids['mod-log'] } }],
  }
  // Discord allows one of each kind but the first, whatever its name.
  const have = filters.find((f) => f.name === filter.name) ?? filters.find((f) => f.trigger_type !== 1 && f.trigger_type === filter.trigger_type)
  if (!have) await change(`stop: ${filter.name.toLowerCase()}`, 'POST', `/guilds/${id}/auto-moderation/rules`, want)
  else {
    const { trigger_type: _, ...rest } = missing(want, have)
    if (rest.trigger_metadata) rest.trigger_metadata = { ...have.trigger_metadata, ...rest.trigger_metadata }
    if (some(rest)) await change(`correct the filter ${filter.name}`, 'PATCH', `/guilds/${id}/auto-moderation/rules/${have.id}`, rest)
  }
}

console.log('Invite')
const invites = await call('GET', `/guilds/${id}/invites`)
let invite = invites.find((i) => i.inviter?.id === me.id && i.max_age === 0 && i.max_uses === 0 && !i.temporary)
if (!invite) invite = await change('make a link that never runs out', 'POST', `/channels/${ids.welcome}/invites`, { max_age: 0, max_uses: 0, unique: true })
if (invite.code) console.log(`  https://discord.gg/${invite.code}`)

const extra = channels.filter((c) => !Object.values(ids).includes(c.id))
if (extra.length) console.log(`Not ours, left alone: ${extra.map((c) => c.name).join(', ')}`)
console.log(changes ? `${changes} ${job === 'apply' ? 'changes made' : 'changes to make'}` : 'Everything is as it should be')
