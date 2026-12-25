// The page works without this. It wakes up the menu, the HUDs and the timers, and points at the right download.
const $ = (selector, root = document) => root.querySelector(selector)
const $$ = (selector, root = document) => [...root.querySelectorAll(selector)]

/* Your computer's download comes first and is the blue one. A Mac can't tell a page which chip it has. */
const agent = navigator.userAgentData?.platform ?? navigator.platform ?? ''
const system = /win/i.test(agent) ? 'windows' : /mac/i.test(agent) && navigator.maxTouchPoints < 2 ? 'mac' : ''
if (system) {
  for (const list of $$('.files')) {
    const mine = $(`[data-os="${system}"]`, list)
    mine.classList.add('yours')
    list.prepend(...$$(`[data-os="${system}"]`, list))
  }
  const open = $('#first-open')
  if (open) open.prepend($(`[data-os="${system}"]`, open))
}

/* A phone can't open any of the files, so it gets a way to send the link to a computer. An iPad says it's a Mac. */
if (/iphone|ipad|ipod|android/i.test(navigator.userAgent) || (/mac/i.test(agent) && navigator.maxTouchPoints > 1)) {
  for (const files of $$('[data-files]')) files.hidden = true
  for (const phone of $$('[data-phone]')) {
    const share = $('[data-share]', phone), copy = $('[data-copy]', phone), said = $('[data-copied]', phone)
    const url = new URL(copy.dataset.copy, location.href).href
    phone.hidden = false
    share.hidden = !navigator.share
    copy.classList.toggle('primary', share.hidden)
    // Closing the share sheet again counts as a failure too, and needs no words.
    share.addEventListener('click', () => navigator.share({ title: 'Gooseify', url }).catch(() => {}))
    copy.addEventListener('click', async () => {
      said.textContent = ''
      try {
        await navigator.clipboard.writeText(url)
        said.textContent = 'Copied. Paste it into a message to yourself'
      } catch {
        said.textContent = `Your browser didn’t allow that. The address is ${url}`
      }
    })
  }
}

/* Finding a mod, in the menu and on the features page */
function finder(root) {
  const mods = $$('[data-mod]', root), tabs = $$('[data-filter]', root), box = $('[data-search]', root), none = $('.none', root)
  const isOn = (mod) => $('input', mod)?.checked ?? 'on' in mod.dataset
  let filter = 'All'
  function draw() {
    const words = box.value.trim().toLowerCase().split(/\s+/)
    for (const mod of mods) {
      const text = `${mod.textContent} ${mod.dataset.category}`.toLowerCase()
      mod.hidden = !words.every((w) => text.includes(w)) || !(filter === 'All' || (filter === 'On' ? isOn(mod) : mod.dataset.category === filter))
    }
    for (const group of $$('[data-group]', root)) group.hidden = !$('[data-mod]:not([hidden])', group)
    none.hidden = mods.some((mod) => !mod.hidden)
  }
  for (const tab of tabs) {
    tab.addEventListener('click', () => {
      filter = tab.dataset.filter
      for (const other of tabs) other.setAttribute('aria-pressed', other === tab)
      draw()
    })
  }
  box.addEventListener('input', draw)
  if (box.value) draw()
}
for (const root of $$('[data-menu], [data-mods]')) finder(root)

/* Right Shift goes to the mods, as in the game. Only on its own, so typing a capital does nothing. */
let alone = false
addEventListener('keydown', (e) => { alone = e.code === 'ShiftRight' && !e.repeat || (alone && e.code === 'ShiftRight') })
addEventListener('pointerdown', () => { alone = false })
addEventListener('keyup', (e) => {
  const box = $('[data-search]')
  if (e.code === 'ShiftRight' && alone && box && !document.activeElement?.matches('input')) {
    box.focus({ preventScroll: true })
    box.closest('[data-menu], .finder').scrollIntoView({ block: 'center', behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' })
  }
  alone = false
})

/* The HUDs in the hero show real values: this page's frames, your clicks, your keys, your clock. */
const huds = $('[data-live-huds]')
if (huds) {
  huds.hidden = false
  const stage = $('[data-stage]'), hudOf = (id) => $(`[data-hud="${id}"]`, huds)

  for (const mod of $$('[data-live]')) {
    const input = $('input', mod), id = mod.dataset.mod
    const apply = () => (id === 'crosshair' ? stage.classList.toggle('crosshair', input.checked) : (hudOf(id).hidden = !input.checked))
    input.addEventListener('change', apply)
    apply()
  }

  const key = (code) => $(`[data-key="${code}"]`, huds)
  addEventListener('keydown', (e) => e.target.matches?.('input[type=search]') || key(e.code)?.classList.add('down'))
  addEventListener('keyup', (e) => key(e.code)?.classList.remove('down'))
  addEventListener('blur', () => $$('.down', huds).forEach((k) => k.classList.remove('down')))

  const clicks = { 0: [], 2: [] }, names = { 0: 'LMB', 2: 'RMB' }
  const button = (n) => $(`[data-button="${n}"]`, huds)
  addEventListener('pointerdown', (e) => {
    if (!(e.button in clicks)) return
    clicks[e.button].push(performance.now())
    button(e.button).classList.add('down')
    readClicks()
  })
  for (const type of ['pointerup', 'pointercancel', 'contextmenu', 'dragend']) addEventListener(type, () => [0, 2].forEach((n) => button(n).classList.remove('down')))
  function readClicks() {
    const now = performance.now()
    for (const n of [0, 2]) {
      clicks[n] = clicks[n].filter((t) => now - t < 1000)
      const text = clicks[n].length ? `${clicks[n].length} CPS` : names[n]
      if (button(n).textContent !== text) button(n).textContent = text
    }
    $('[data-cps]', huds).textContent = `${clicks[0].length} | ${clicks[2].length}`
  }

  const started = performance.now()
  let frames = 0, since = started, running = false
  function frame(now) {
    if (!running) return
    frames++
    if (now - since >= 500) {
      $('[data-fps]', huds).textContent = Math.round((frames * 1000) / (now - since))
      frames = 0
      since = now
      const played = Math.floor((now - started) / 1000)
      $('[data-session]', huds).textContent = `${Math.floor(played / 60)}:${String(played % 60).padStart(2, '0')}`
      $('[data-clock]', huds).textContent = new Date().toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' })
      readClicks()
    }
    requestAnimationFrame(frame)
  }
  new IntersectionObserver(([seen]) => {
    const start = seen.isIntersecting && !running
    running = seen.isIntersecting
    if (start) {
      frames = 0
      since = performance.now()
      requestAnimationFrame(frame)
    }
  }).observe(huds)

  /* Drag them, or move them with the arrow keys. They stay inside the hero. */
  const said = $('[data-said]', huds)
  for (const hud of $$('.drag', huds)) {
    const at = { x: 0, y: 0 }
    let grab
    function move(x, y) {
      const area = stage.getBoundingClientRect(), box = hud.getBoundingClientRect()
      const left = box.left - at.x, top = box.top - at.y
      at.x = Math.round(Math.min(Math.max(x, area.left + 8 - left), area.right - 8 - box.width - left))
      at.y = Math.round(Math.min(Math.max(y, area.top - top), area.bottom - 8 - box.height - top))
      hud.style.setProperty('--x', `${at.x}px`)
      hud.style.setProperty('--y', `${at.y}px`)
    }
    hud.addEventListener('pointerdown', (e) => {
      if (e.button !== 0) return
      grab = { x: e.clientX - at.x, y: e.clientY - at.y }
      hud.setPointerCapture(e.pointerId)
    })
    hud.addEventListener('pointermove', (e) => {
      if (!grab) return
      hud.classList.add('dragging')
      move(e.clientX - grab.x, e.clientY - grab.y)
    })
    hud.addEventListener('lostpointercapture', () => {
      grab = undefined
      hud.classList.remove('dragging')
    })
    hud.addEventListener('keydown', (e) => {
      const [dx, dy, where] = { ArrowLeft: [-16, 0, 'left'], ArrowRight: [16, 0, 'right'], ArrowUp: [0, -16, 'up'], ArrowDown: [0, 16, 'down'] }[e.key] ?? []
      if (!where) return
      e.preventDefault()
      move(at.x + dx, at.y + dy)
      said.textContent = `Moved ${where}`
    })
    addEventListener('resize', () => (at.x || at.y) && move(at.x, at.y))
  }
}

/* The HUD section plays a small game while it's on screen. Under reduced motion it waits for its button. */
const still = matchMedia('(prefers-reduced-motion: reduce)').matches
const field = $('[data-match]')
if (field) {
  import('./match.js').then(({ match }) => {
    const draw = match(field), button = $('[data-play]', field), label = $('span', button)
    let at = 0, last = 0, playing = !still, seen = false, asked = 0
    function frame(now) {
      // A long gap means the tab was away, and the game waited.
      at += Math.min(Math.max(now - last, 0), 100) / 1000
      last = now
      draw(at)
      asked = requestAnimationFrame(frame)
    }
    function run() {
      cancelAnimationFrame(asked)
      last = performance.now()
      if (playing && seen) asked = requestAnimationFrame(frame)
      label.textContent = playing ? 'Pause' : 'Play'
      button.classList.toggle('paused', !playing)
    }
    button.addEventListener('click', () => { playing = !playing; run() })
    new IntersectionObserver(([on]) => { seen = on.isIntersecting; run() }).observe(field)
    $('[data-playing]', field).hidden = false
  })
}

/* Timers anywhere else run too, slowly enough to read. */
const timers = $$('[data-count]').filter((el) => !el.closest('[data-match]')).map((el) => ({ el, left: Number(el.dataset.from), step: el.dataset.count === 'up' ? 1 : -1, loop: Number(el.dataset.loop) || Number(el.dataset.from) }))
if (timers.length && !still) {
  setInterval(() => {
    if (document.hidden) return
    for (const t of timers) {
      t.left += t.step
      if (t.left < 0) t.left = t.loop
      t.el.textContent = 'loop' in t.el.dataset ? `${t.left}s` : `${Math.floor(t.left / 60)}:${String(t.left % 60).padStart(2, '0')}`
    }
  }, 1000)
}
