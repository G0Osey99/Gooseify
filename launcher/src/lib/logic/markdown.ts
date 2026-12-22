/** A small, safe subset of Markdown for release notes: data in, data out, never HTML. */
export type Inline =
  | { type: 'text' | 'code' | 'strong' | 'em'; text: string }
  | { type: 'link'; text: string; url: string }

export type Block =
  | { type: 'heading'; content: Inline[] }
  | { type: 'paragraph'; content: Inline[] }
  | { type: 'list'; items: Inline[][] }
  | { type: 'code'; text: string }

const INLINE = /`([^`]+)`|\*\*([^*]+)\*\*|\*([^*\s][^*]*)\*|\[([^\]]*)\]\(([^)\s]+)\)/g

export function safeUrl(url: string): string | null {
  try {
    const parsed = new URL(url)
    return parsed.protocol === 'https:' || parsed.protocol === 'http:' ? parsed.href : null
  } catch {
    return null
  }
}

function inlineToken(match: RegExpExecArray): Inline {
  const [, code, strong, em, label, url] = match
  if (code !== undefined) return { type: 'code', text: code }
  if (strong !== undefined) return { type: 'strong', text: strong }
  if (em !== undefined) return { type: 'em', text: em }
  const safe = safeUrl(url ?? '')
  return safe ? { type: 'link', text: label || safe, url: safe } : { type: 'text', text: label ?? '' }
}

export function parseInline(source: string): Inline[] {
  const out: Inline[] = []
  let last = 0
  for (const match of source.matchAll(INLINE)) {
    if (match.index > last) out.push({ type: 'text', text: source.slice(last, match.index) })
    out.push(inlineToken(match))
    last = match.index + match[0].length
  }
  if (last < source.length) out.push({ type: 'text', text: source.slice(last) })
  return out
}

const HEADING = /^#{1,6}\s+(.*)$/
const ITEM = /^\s*(?:[-*+]|\d+\.)\s+(.*)$/
const FENCE = /^\s*```/

interface Reader {
  lines: string[]
  at: number
}

function readCode(r: Reader): Block {
  const body: string[] = []
  r.at++
  while (r.at < r.lines.length && !FENCE.test(r.lines[r.at]!)) body.push(r.lines[r.at++]!)
  r.at++
  return { type: 'code', text: body.join('\n') }
}

function readList(r: Reader): Block {
  const items: string[] = []
  while (r.at < r.lines.length) {
    const line = r.lines[r.at]!
    const item = ITEM.exec(line)
    if (item) items.push(item[1]!)
    else if (/^\s+\S/.test(line)) items[items.length - 1] += ` ${line.trim()}`
    else break
    r.at++
  }
  return { type: 'list', items: items.map(parseInline) }
}

const startsBlock = (line: string) => !line.trim() || HEADING.test(line) || ITEM.test(line) || FENCE.test(line)

function readParagraph(r: Reader): Block {
  const body = [r.lines[r.at++]!.trim()]
  while (r.at < r.lines.length && !startsBlock(r.lines[r.at]!)) body.push(r.lines[r.at++]!.trim())
  return { type: 'paragraph', content: parseInline(body.join(' ')) }
}

function readBlock(r: Reader): Block | null {
  const line = r.lines[r.at]!
  if (!line.trim()) {
    r.at++
    return null
  }
  if (FENCE.test(line)) return readCode(r)
  if (ITEM.test(line)) return readList(r)
  const heading = HEADING.exec(line)
  if (!heading) return readParagraph(r)
  r.at++
  return { type: 'heading', content: parseInline(heading[1]!) }
}

export function parseMarkdown(source: string): Block[] {
  const r: Reader = { lines: source.replace(/\r\n?/g, '\n').split('\n'), at: 0 }
  const blocks: Block[] = []
  while (r.at < r.lines.length) {
    const block = readBlock(r)
    if (block) blocks.push(block)
  }
  return blocks
}
