// Draws pictures and films from the website's own panels and styles, with Google Chrome and ffmpeg.
// Used by pictures.mjs beside this. Nothing here goes on the website.
import { execFile, spawn } from 'node:child_process'
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { goose } from '../src/html.mjs'
import { modules } from '../src/modules.mjs'
import * as panels from '../src/panels.mjs'

export { esc, goose, icon } from '../src/html.mjs'
export { panels }
export const ROOT = fileURLToPath(new URL('../../', import.meta.url))
const read = (path) => readFileSync(join(ROOT, path), 'utf8')
export const mods = modules()
export const bench = JSON.parse(read('site/data/bench.json'))
/** The version people get from the website. */
export const VERSION = JSON.parse(read('site/data/release.json')).version

const MATCH = read('site/src/match.js').replaceAll('export ', '')
const CSS = read('site/src/site.css').replaceAll("url('fonts/", `url('${pathToFileURL(join(ROOT, 'site/static/fonts')).href}/`) + read('site/shots/kit.css')

/** The menu as it is after installing: the site switches its clock on for show. */
export const menu = () => panels.menu(mods, VERSION).replace(/(aria-label="Clock") checked/, '$1')
export const launcher = () => panels.launcher(VERSION, ['One launcher', `${mods.length} mods in one menu`, 'Hypixel stats built in', 'Made to run fast'])
export const mark = (size = 48) => `<p class="mark">${goose(size, 1.9)}Gooseify</p>`

/**
 * One page to draw. w and h are its size, scale how many pixels each of those becomes, clear leaves out the background.
 * back is a picture that fills the page behind the rest, and at says which part of it to keep when the shapes differ.
 * A film brings its own script with a draw(t) in it, and when is the second it opens at.
 */
const page = ({ w, h, css = '', body = '', back, at = '50% 50%', clear, film, when = 0 }) => `<!doctype html><html lang="en"${clear ? ' data-clear' : ''}><meta charset="utf-8"><style>${CSS}
html, body { width: ${w}px; height: ${h}px; min-width: 0; overflow: hidden; }${css}</style><body>
${back ? `<img class="back" src="${pathToFileURL(resolve(back)).href}" style="object-position:${at}" alt="">` : ''}<div id="over">${body}</div>
${film ? `<script>${MATCH}
${film}
document.fonts.ready.then(() => draw(${when}))</script>` : ''}</body></html>`

const run = (what, args) => new Promise((yes, no) => execFile(what, args, (e) => (e ? no(e) : yes())))

/** One Chrome with one page, kept in a folder of its own under the system's temporary one. */
async function chrome(n) {
  const folder = join(tmpdir(), 'gooseify-pictures', `${process.pid}-${n}`)
  mkdirSync(folder, { recursive: true })
  const child = spawn('/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', ['--headless=new', `--user-data-dir=${folder}/chrome`, '--remote-debugging-port=0', '--hide-scrollbars', '--allow-file-access-from-files', '--no-first-run', 'about:blank'])
  const address = await new Promise((yes, no) => {
    let said = ''
    child.stderr.on('data', (d) => { said += d; const m = said.match(/ws:\/\/\S+/); if (m) yes(m[0]) })
    child.on('error', no)
  })
  const [tab] = (await (await fetch(`http://127.0.0.1:${new URL(address).port}/json`)).json()).filter((t) => t.type === 'page')
  const socket = new WebSocket(tab.webSocketDebuggerUrl)
  await new Promise((yes) => { socket.onopen = yes })
  const waiting = new Map(), events = new Map()
  let id = 0
  socket.onmessage = ({ data }) => {
    const m = JSON.parse(data)
    if (m.id) m.error ? waiting.get(m.id)[1](new Error(m.error.message)) : waiting.get(m.id)[0](m.result)
    else events.get(m.method)?.(m.params)
  }
  const send = (method, params = {}) => new Promise((yes, no) => { waiting.set(++id, [yes, no]); socket.send(JSON.stringify({ id, method, params })) })
  const tell = async (expression) => {
    const { exceptionDetails: wrong, result } = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true })
    if (wrong) throw new Error(wrong.exception?.description ?? wrong.text)
    return result.value
  }
  await send('Page.enable')
  return {
    tell,
    async open(about) {
      const { w, h, scale = 2, clear } = about, file = join(folder, 'page.html')
      writeFileSync(file, page(about))
      await send('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: scale, mobile: false })
      await send('Emulation.setDefaultBackgroundColorOverride', clear ? { color: { r: 0, g: 0, b: 0, a: 0 } } : {})
      const loaded = new Promise((yes) => events.set('Page.loadEventFired', yes))
      await send('Page.navigate', { url: pathToFileURL(file).href })
      await loaded
      await tell('Promise.all([document.fonts.ready, ...[...document.images].map((i) => i.decode())]).then(() => new Promise((yes) => requestAnimationFrame(() => requestAnimationFrame(() => yes(true)))))')
    },
    async take() {
      return Buffer.from((await send('Page.captureScreenshot', { format: 'png', optimizeForSpeed: true })).data, 'base64')
    },
    folder,
    close() { socket.close(); child.stderr.destroy(); child.unref(); child.kill('SIGKILL') },
  }
}

/** Draws [file, about] pairs. A .webp gets smaller on the way. Four at a time, so the computer stays usable. */
export async function pictures(jobs, at = 4) {
  const list = [...jobs]
  await Promise.all(Array.from({ length: Math.min(at, list.length) }, async (_, n) => {
    const one = await chrome(n)
    try {
      while (list.length) {
        const [file, about] = list.shift(), out = resolve(file), png = out.endsWith('.png') ? out : join(one.folder, 'picture.png')
        mkdirSync(dirname(out), { recursive: true })
        await one.open(about)
        writeFileSync(png, await one.take())
        if (png !== out) await run('cwebp', ['-quiet', '-q', String(about.quality ?? 90), '-m', '6', '-alpha_q', '100', png, '-o', out])
      }
    } finally { one.close() }
  }))
}

/** Films about's draw(t) from one second to another, as a .mp4 or, for a README, a .webp that moves by itself. Several pages share the frames.
 * under is a film that plays round and round behind the page, and crop the part of it to keep, as ffmpeg's crop takes it.
 * Each page rests after a frame, for rest times as long as it took, so the computer stays usable. */
export async function film(file, about, { from = 0, secs, fps = 60, at = 1, rest = 3 }) {
  const out = resolve(file), total = Math.round(secs * fps), { w, h, scale = 2, under, crop } = about
  mkdirSync(dirname(out), { recursive: true })
  const moving = out.endsWith('.webp'), pages = await Promise.all(Array.from({ length: at }, (_, n) => chrome(`film-${n}`)))
  const frame = (i) => join(pages[0].folder, `${String(i).padStart(5, '0')}.png`), ready = new Map()
  const size = `${Math.round(w * scale)}:${Math.round(h * scale)}`, last = moving ? 'format=rgb24' : 'scale=out_color_matrix=bt709:out_range=tv,format=yuv420p'
  const ffmpeg = spawn('ffmpeg', ['-y', '-loglevel', 'error', ...(under ? ['-stream_loop', '-1', '-i', resolve(under)] : []), '-f', 'image2pipe', '-c:v', 'png', '-framerate', String(fps), '-i', '-',
    '-filter_complex', under ? `[0:v]fps=${fps},${crop ? `crop=${crop},` : ''}scale=${size}:in_color_matrix=bt709:flags=lanczos,format=gbrp[b];[1:v]format=rgba[p];[b][p]overlay=format=gbrp:shortest=1,${last}[v]` : `[0:v]${last}[v]`, '-map', '[v]', '-frames:v', String(total),
    ...(moving ? ['-start_number', '0', join(pages[0].folder, '%05d.png')] : ['-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709', '-c:v', 'libx264', '-preset', 'slow', '-crf', '16', '-movflags', '+faststart', out])], { stdio: ['pipe', 'inherit', 'inherit'] })
  const done = new Promise((yes, no) => { ffmpeg.on('error', no).on('close', (code) => (code === 0 ? yes() : no(new Error(`ffmpeg stopped with ${code}`)))) })
  done.catch(() => {})
  let next = 0
  try {
    await Promise.all(pages.map((p) => p.open({ ...about, clear: about.clear || !!under })))
    await Promise.all(pages.map(async (p, n) => {
      for (let i = n; i < total; i += at) {
        const began = performance.now()
        await p.tell(`draw(${from + i / fps}), new Promise((yes) => requestAnimationFrame(() => yes(1)))`)
        ready.set(i, await p.take())
        await new Promise((yes) => setTimeout(yes, (performance.now() - began) * rest))
        while (ready.has(next)) {
          const one = ready.get(next)
          ready.delete(next++)
          if (!ffmpeg.stdin.write(one)) await Promise.race([new Promise((yes) => ffmpeg.stdin.once('drain', yes)), done])
        }
      }
    }))
    ffmpeg.stdin.end()
    await done
  } catch (e) {
    ffmpeg.kill()
    throw e
  } finally { for (const p of pages) p.close() }
  // A whole frame now and then, or what has faded away leaves a trace.
  if (moving) await run('img2webp', ['-loop', '0', '-kmin', '5', '-kmax', '20', ...Array.from({ length: total }, (_, i) => ['-lossy', '-q', String(about.quality ?? 80), '-m', '4', '-d', String(Math.round(1000 / fps)), frame(i)]).flat(), '-o', out])
}
