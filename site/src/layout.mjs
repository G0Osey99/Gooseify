import { each, goose, icon } from './html.mjs'

export const REPO = 'https://github.com/G0Osey99/Gooseify'
export const DISCORD = 'https://discord.gg/GMqtfcDnms'
const NAV = [['features/', 'Features'], ['compare/', 'Compare'], ['faq/', 'FAQ']]

/** The page around every page. `path` is where it lives, like "faq/", and links stay relative so any address works. */
export function layout({ path, title, about, body, base, version }) {
  const up = path === '404.html' ? base : '../'.repeat(path.split('/').length - 1) || './'
  const link = (to) => up + to
  const full = title === 'Gooseify' ? 'Gooseify, a free and open 1.8.9 client' : `${title} | Gooseify`
  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${full}</title>
<meta name="description" content="${about}">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src 'self'; style-src 'self'; script-src 'self'; font-src 'self'; base-uri 'none'; form-action 'none'">
<meta name="theme-color" content="#141415">
<meta name="color-scheme" content="dark">
${path === '404.html' ? '<meta name="robots" content="noindex">' : `<link rel="canonical" href="${base}${path}">`}
<meta property="og:type" content="website">
<meta property="og:title" content="${full}">
<meta property="og:description" content="${about}">
<meta property="og:url" content="${base}${path === '404.html' ? '' : path}">
<meta property="og:image" content="${base}img/share.png">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:image:alt" content="Our goose beside a bed, with Gooseify's session, alert and game panels">
<meta name="twitter:card" content="summary_large_image">
<link rel="icon" href="${link('img/icon.svg')}" type="image/svg+xml">
<link rel="apple-touch-icon" href="${link('img/icon-180.png')}">
<link rel="preload" href="${link('fonts/inter-medium.woff2')}" as="font" type="font/woff2" crossorigin>
<link rel="preload" href="${link('fonts/inter-semibold.woff2')}" as="font" type="font/woff2" crossorigin>
<link rel="stylesheet" href="${link('site.css')}">
${path === '' ? `<script type="application/ld+json">${JSON.stringify({
    '@context': 'https://schema.org', '@type': 'SoftwareApplication', name: 'Gooseify', description: about, url: base, image: `${base}img/share.png`, softwareVersion: version,
    applicationCategory: 'GameApplication', operatingSystem: 'Windows 10, Windows 11, macOS 11 or later', downloadUrl: `${base}download/`, isAccessibleForFree: true,
    license: 'https://opensource.org/license/mit', offers: { '@type': 'Offer', price: 0, priceCurrency: 'USD' }, sameAs: [REPO, DISCORD],
  }).replaceAll('<', '\\u003c')}</script>` : ''}
<script type="module" src="${link('site.js')}"></script>
</head>
<body>
<a class="skip" href="#main">Skip to the page</a>
<header class="top wrap">
  <a class="brand" href="${link('')}">${goose(28)}<span>Gooseify</span></a>
  <nav aria-label="Pages">${each(NAV, ([to, name]) => `<a href="${link(to)}"${path === to ? ' aria-current="page"' : ''}>${name}</a>`)}<a href="${DISCORD}">Discord</a><a href="${REPO}">GitHub</a></nav>
  <a class="btn" href="${link('download/')}"${path === 'download/' ? ' aria-current="page"' : ''}>Download</a>
</header>
<main id="main">${body(link)}</main>
<footer class="foot">
  <div class="wrap">
    <div class="foot-brand">${goose(56, 1.4)}<p>Free and open source, under the MIT licence.<br>Version ${version}</p></div>
    <nav aria-label="Footer">
      ${each([...NAV, ['download/', 'Download']], ([to, name]) => `<a href="${link(to)}">${name}</a>`)}
      <a href="${link('')}#privacy">Privacy</a>
      <a href="${REPO}">Source code</a>
      <a href="${REPO}/releases">All versions</a>
      <a href="${REPO}/issues">Report a bug</a>
      <a href="${DISCORD}">Discord</a>
    </nav>
    <p class="legal">Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft. Not affiliated with or endorsed by Hypixel. You need to own Minecraft: Java Edition. The players in the pictures are made up.</p>
  </div>
</footer>
</body>
</html>
`
}
