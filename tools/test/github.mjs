// A stand-in for the parts of GitHub's releases API that tools/golive.mjs and site/release.mjs use. A launcher built with
// GOOSEIFY_UPDATE_SOURCE set to its address reads the same releases from /releases.json.

import { createServer } from 'node:http'

export async function fakeGithub(repository = 'G0Osey99/Gooseify') {
  /** Newest first, as the real one mostly gives them. Each asset keeps its bytes in `data`. */
  const releases = []
  let ids = 0
  let base = ''
  const api = `/repos/${repository}/releases`

  const shown = (release) => ({
    ...release,
    upload_url: `${base}/upload/${release.id}/assets{?name,label}`,
    assets: release.assets.map(({ data, ...a }) => ({ ...a, size: data.length, url: `${base}${api}/assets/${a.id}`, browser_download_url: `${base}/download/${release.tag_name}/${a.name}` })),
  })
  const find = (id) => releases.flatMap((r) => r.assets.map((a) => [r, a])).find(([, a]) => a.id === id) ?? []

  const server = createServer(async (request, response) => {
    const url = new URL(request.url, base)
    const chunks = []
    for await (const chunk of request) chunks.push(chunk)
    const body = Buffer.concat(chunks)
    const answer = (status, value) => {
      response.statusCode = status
      response.end(Buffer.isBuffer(value) ? value : JSON.stringify(value ?? {}))
    }
    const route = `${request.method} ${url.pathname}`
    let match
    if (route === `GET ${api}` || route === 'GET /releases.json') return answer(200, releases.map(shown))
    if (route === `GET ${api}/latest` || route.startsWith(`GET ${api}/tags/`)) {
      const release = releases.find((r) => (route.endsWith('/latest') ? r.make_latest === 'true' : route.endsWith(`/tags/${r.tag_name}`)))
      return release ? answer(200, shown(release)) : answer(404)
    }
    if (request.method === 'GET' && (match = url.pathname.match(/^\/download\/([^/]+)\/([^/]+)$/))) {
      const file = releases.find((r) => r.tag_name === match[1])?.assets.find((a) => a.name === match[2])
      return file ? answer(200, file.data) : answer(404)
    }
    if ((match = route.match(/^(\w+) .*\/releases\/assets\/(\d+)$/))) {
      const [release, file] = find(Number(match[2]))
      if (!file) return answer(404)
      if (match[1] === 'GET') return answer(200, request.headers.accept === 'application/octet-stream' ? file.data : file)
      if (match[1] === 'DELETE') release.assets.splice(release.assets.indexOf(file), 1)
      if (match[1] === 'PATCH') {
        const { name } = JSON.parse(body)
        if (release.assets.some((a) => a.name === name)) return answer(422)
        file.name = name
      }
      return answer(200, file)
    }
    if ((match = route.match(/^POST \/upload\/(\d+)\/assets$/))) {
      const release = releases.find((r) => r.id === Number(match[1]))
      const name = url.searchParams.get('name')
      if (release.assets.some((a) => a.name === name)) return answer(422)
      const file = { id: ++ids, name, data: body }
      release.assets.push(file)
      return answer(201, { id: file.id, name, url: `${base}${api}/assets/${file.id}` })
    }
    if ((match = route.match(/^(GET|PATCH) .*\/releases\/(\d+)$/))) {
      const release = releases.find((r) => r.id === Number(match[2]))
      if (match[1] === 'PATCH') Object.assign(release, JSON.parse(body))
      return answer(200, shown(release))
    }
    answer(404)
  })
  await new Promise((done) => server.listen(0, '127.0.0.1', done))
  base = `http://127.0.0.1:${server.address().port}`

  return {
    base,
    releases,
    close: () => server.close(),
    add(tag, files) {
      const assets = Object.entries(files).map(([name, data]) => ({ id: ++ids, name, data: Buffer.from(data) }))
      const release = { id: ++ids, tag_name: tag, name: `${tag} (being tested)`, body: `- **Notes of ${tag}**`, draft: false, prerelease: true, assets }
      releases.unshift(release)
      return release
    },
  }
}
