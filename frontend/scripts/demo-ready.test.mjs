import assert from 'node:assert/strict'
import test from 'node:test'
import { waitForBackend } from './demo-ready.mjs'

const launchId = 'b79daf6d-4d37-4fa9-a212-e73963bd81b6'
const reply = (status = 200, body = '{"status":"UP"}', marker = launchId) =>
  new Response(body, { status, headers: { 'X-CodeLens-Launch-Id': marker } })
const endpoint = 'http://127.0.0.1:8080/api/v1/health/ready'
const clock = () => {
  let ms = 0
  return { now: () => ms, sleep: async duration => { ms += duration } }
}

test('retries network and non-OK responses until the child is ready', async () => {
  let attempt = 0
  const result = await waitForBackend(endpoint, {
    ...clock(), launchId, timeoutMs: 2000, isRunning: () => true,
    request: async (url, options) => {
      assert.equal(url, endpoint)
      assert.equal(options.redirect, 'manual')
      assert.ok(options.signal instanceof AbortSignal)
      if (++attempt === 1) throw new Error('not listening')
      return reply(attempt === 3 ? 200 : 503)
    },
  })
  assert.equal(result, true)
  assert.equal(attempt, 3)
})

test('never waits indefinitely for a child which stays alive but is not ready', async () => {
  const ticker = clock()
  let attempt = 0
  await assert.rejects(waitForBackend(endpoint, {
    ...ticker, launchId, timeoutMs: 1250, isRunning: () => true,
    request: async () => { attempt++; return reply(503) },
  }), /2 秒内未就绪/)
  assert.equal(attempt, 3)
  assert.equal(ticker.now(), 1250)
})

test('does not start a frontend for a child which exits during a successful probe', async () => {
  let running = true
  const result = await waitForBackend(endpoint, {
    ...clock(), launchId, timeoutMs: 2000, isRunning: () => running,
    request: async () => { running = false; return reply() },
  })
  assert.equal(result, false)
})

test('rejects an unrelated HTTP server even when its health is UP', async () => {
  for (const response of [new Response('index'), reply(200, '{"status":"UP"}', 'other')]) {
    await assert.rejects(waitForBackend(endpoint, {
      ...clock(), launchId, timeoutMs: 2000, isRunning: () => true, request: async () => response,
    }), /端口占用/)
    assert.equal(response.bodyUsed, true)
  }
})

test('only accepts an explicit 200 UP, not redirects, malformed JSON or DOWN', async () => {
  const responses = [reply(302), reply(202), reply(200, '<html>'), reply(200, '{"status":"DOWN"}'),
    reply(200, '{"status":"UP","other":true}'), reply()]
  const ticker = clock()
  assert.equal(await waitForBackend(endpoint, {
    ...ticker, launchId, timeoutMs: 3000, isRunning: () => true, request: async () => responses.shift(),
  }), true)
  assert.equal(ticker.now(), 2500)
})

test('isolated demo stores its password in a private, removable file', async () => {
  const { createDemoCredentials } = await import('./demo-credentials.mjs')
  const { readFileSync, statSync, existsSync } = await import('node:fs')
  const { dirname } = await import('node:path')
  const credentials = createDemoCredentials()
  try {
    assert.equal(readFileSync(credentials.file, 'utf8').trim(), credentials.password)
    if (process.platform !== 'win32') {
      assert.equal(statSync(dirname(credentials.file)).mode & 0o777, 0o700)
      assert.equal(statSync(credentials.file).mode & 0o777, 0o600)
    }
  } finally {
    credentials.cleanup()
  }
  credentials.cleanup()
  assert.equal(existsSync(dirname(credentials.file)), false)
})
