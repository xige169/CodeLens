import assert from 'node:assert/strict'
import test from 'node:test'
import { waitForBackend } from './demo-ready.mjs'

const endpoint = 'http://127.0.0.1:8080/api/v1/health/ready'
const clock = () => {
  let ms = 0
  return { now: () => ms, sleep: async duration => { ms += duration } }
}

test('retries network and non-OK responses until the child is ready', async () => {
  let attempt = 0
  const result = await waitForBackend(endpoint, {
    ...clock(), timeoutMs: 2000, isRunning: () => true,
    request: async (url, options) => {
      assert.equal(url, endpoint)
      assert.equal(options.redirect, 'manual')
      assert.ok(options.signal instanceof AbortSignal)
      if (++attempt === 1) throw new Error('not listening')
      return { ok: attempt === 3 }
    },
  })
  assert.equal(result, true)
  assert.equal(attempt, 3)
})

test('never waits indefinitely for a child which stays alive but is not ready', async () => {
  const ticker = clock()
  let attempt = 0
  await assert.rejects(waitForBackend(endpoint, {
    ...ticker, timeoutMs: 1250, isRunning: () => true,
    request: async () => { attempt++; return { ok: false } },
  }), /2 秒内未就绪/)
  assert.equal(attempt, 3)
  assert.equal(ticker.now(), 1250)
})

test('does not start a frontend for a child which exits during a successful probe', async () => {
  let running = true
  const result = await waitForBackend(endpoint, {
    ...clock(), timeoutMs: 2000, isRunning: () => running,
    request: async () => { running = false; return { ok: true } },
  })
  assert.equal(result, false)
})
