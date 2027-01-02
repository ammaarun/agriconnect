import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { DEFAULT_REQUEST_TIMEOUT_MS } from '../src/api/client.js';
import {
  BACKEND_WARMUP_MESSAGES,
  BACKEND_WARMUP_STATUS,
  createBackendWarmupController,
  isRetryableWarmupError,
} from '../src/utils/backendWarmup.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const loginJsxPath = path.resolve(__dirname, '../src/pages/LoginPage.jsx');
const registerJsxPath = path.resolve(__dirname, '../src/pages/RegisterPage.jsx');
const bannerJsxPath = path.resolve(__dirname, '../src/components/ServerConnectionBanner.jsx');
const cssPath = path.resolve(__dirname, '../src/styles/components.css');

function createFakeClock() {
  let currentMs = 1_000_000;
  let nextId = 1;
  const timers = new Map();

  async function flushMicrotasks() {
    for (let i = 0; i < 8; i += 1) {
      await Promise.resolve();
    }
  }

  return {
    now: () => currentMs,
    setTimer: (fn, ms) => {
      const id = nextId++;
      timers.set(id, { fn, triggerAt: currentMs + Math.max(0, ms) });
      return id;
    },
    clearTimer: (id) => {
      timers.delete(id);
    },
    flushMicrotasks,
    async advanceBy(ms) {
      const target = currentMs + ms;
      await flushMicrotasks();
      while (true) {
        let nextTimer = null;
        let nextTimerId = null;
        for (const [id, entry] of timers.entries()) {
          if (entry.triggerAt <= target && (!nextTimer || entry.triggerAt < nextTimer.triggerAt)) {
            nextTimer = entry;
            nextTimerId = id;
          }
        }
        if (!nextTimer) break;
        timers.delete(nextTimerId);
        currentMs = nextTimer.triggerAt;
        nextTimer.fn();
        await flushMicrotasks();
      }
      currentMs = target;
    },
    pendingCount: () => timers.size,
  };
}

test('warm backend resolves quickly, preserves 20s timeout, and skips duplicate cached checks', async () => {
  const clock = createFakeClock();
  let healthCalls = 0;
  let observedTimeout = null;

  const controller = createBackendWarmupController({
    now: clock.now,
    setTimer: clock.setTimer,
    clearTimer: clock.clearTimer,
    abortGraceMs: 0,
    checkHealth: async (_signal, timeoutMs) => {
      healthCalls += 1;
      observedTimeout = timeoutMs;
      return { data: { status: 'UP' } };
    },
  });

  const seenStatuses = [];
  const unsubscribe = controller.subscribe((s) => seenStatuses.push(s.status));
  const result = await controller.start();

  assert.equal(healthCalls, 1);
  assert.equal(observedTimeout, DEFAULT_REQUEST_TIMEOUT_MS);
  assert.equal(DEFAULT_REQUEST_TIMEOUT_MS, 20000);
  assert.equal(result.status, BACKEND_WARMUP_STATUS.READY);
  assert.equal(result.message, 'Server is ready. You can sign in.');
  assert.deepEqual(seenStatuses, [
    BACKEND_WARMUP_STATUS.IDLE,
    BACKEND_WARMUP_STATUS.CONNECTING,
    BACKEND_WARMUP_STATUS.READY,
  ]);
  assert.equal(clock.pendingCount(), 0);

  // Remounting within warmTtlMs does not fire a duplicate health request
  unsubscribe();
  const remountSeen = [];
  const unsubscribe2 = controller.subscribe((s) => remountSeen.push(s.status));
  await controller.start();
  assert.equal(healthCalls, 1);
  assert.equal(remountSeen.at(-1), BACKEND_WARMUP_STATUS.READY);
  unsubscribe2();
});

test('sleeping backend transitions to slow message and automatically retries timeouts/503s until ready', async () => {
  const clock = createFakeClock();
  let attempt = 0;
  const seenEvents = [];

  const controller = createBackendWarmupController({
    now: clock.now,
    setTimer: clock.setTimer,
    clearTimer: clock.clearTimer,
    slowThresholdMs: 4000,
    retryDelayMs: 2500,
    maxColdStartAttempts: 5,
    abortGraceMs: 0,
    checkHealth: () => {
      attempt += 1;
      if (attempt === 1) {
        return new Promise((_resolve, reject) => {
          clock.setTimer(() => {
            const err = new Error('timeout of 20000ms exceeded');
            err.code = 'ECONNABORTED';
            reject(err);
          }, 4500);
        });
      }
      if (attempt === 2) {
        return Promise.reject({ response: { status: 503 } });
      }
      return Promise.resolve({ data: { status: 'UP' } });
    },
  });

  const unsubscribe = controller.subscribe((s) => {
    seenEvents.push({ status: s.status, message: s.message });
  });

  const promise = controller.start();
  // Let attempt 1 advance past slowThresholdMs (4000ms), reject at 4500ms, retry at 7000ms & 9500ms
  await clock.advanceBy(12000);
  const finalState = await promise;

  assert.equal(attempt, 3);
  assert.equal(finalState.status, BACKEND_WARMUP_STATUS.READY);
  assert.ok(seenEvents.some((e) => e.message === 'Connecting to AgriConnect server...'));
  assert.ok(seenEvents.some((e) => e.message === 'Server connection is taking longer than expected. Please wait.'));
  assert.equal(seenEvents.at(-1).message, 'Server is ready. You can sign in.');
  assert.equal(clock.pendingCount(), 0);
  unsubscribe();
});

test('unavailable backend stops after bounded retries and recovers cleanly on manual retry', async () => {
  const clock = createFakeClock();
  let calls = 0;
  let shouldSucceed = false;

  const controller = createBackendWarmupController({
    now: clock.now,
    setTimer: clock.setTimer,
    clearTimer: clock.clearTimer,
    slowThresholdMs: 4000,
    retryDelayMs: 1000,
    networkRetryLimit: 3,
    abortGraceMs: 0,
    checkHealth: async () => {
      calls += 1;
      if (!shouldSucceed) {
        const networkErr = new Error('Network Error');
        networkErr.code = 'ERR_NETWORK';
        throw networkErr;
      }
      return { data: { status: 'UP' } };
    },
  });

  const unsubscribe = controller.subscribe(() => {});
  const runPromise = controller.start();
  await Promise.resolve();
  await clock.advanceBy(5000);
  const unavailableState = await runPromise;

  assert.equal(calls, 3);
  assert.equal(unavailableState.status, BACKEND_WARMUP_STATUS.UNAVAILABLE);
  assert.equal(unavailableState.message, BACKEND_WARMUP_MESSAGES.unavailable);
  assert.equal(clock.pendingCount(), 0);

  // Manual retry succeeds when backend returns
  shouldSucceed = true;
  const recoveredState = await controller.retry();
  assert.equal(calls, 4);
  assert.equal(recoveredState.status, BACKEND_WARMUP_STATUS.READY);
  unsubscribe();
});

test('navigating away during pre-warming aborts active request, clears timers, and prevents stale state updates', async () => {
  const clock = createFakeClock();
  let aborted = false;
  let resolveHealth = null;

  const controller = createBackendWarmupController({
    now: clock.now,
    setTimer: clock.setTimer,
    clearTimer: clock.clearTimer,
    abortGraceMs: 0,
    checkHealth: (signal) =>
      new Promise((resolve, reject) => {
        signal.addEventListener('abort', () => {
          aborted = true;
          const err = new Error('canceled');
          err.code = 'ERR_CANCELED';
          reject(err);
        });
        resolveHealth = resolve;
      }),
  });

  const postUnmountEvents = [];
  let unmounted = false;
  const unsubscribe = controller.subscribe((s) => {
    if (unmounted) {
      postUnmountEvents.push(s);
    }
  });

  const runPromise = controller.start();
  await clock.advanceBy(4500);
  assert.equal(controller.getSnapshot().status, BACKEND_WARMUP_STATUS.SLOW);

  unmounted = true;
  unsubscribe();
  if (resolveHealth) resolveHealth({ data: { status: 'UP' } });
  await runPromise;

  assert.equal(aborted, true);
  assert.equal(postUnmountEvents.length, 0);
  assert.equal(clock.pendingCount(), 0);
  assert.equal(controller.getSnapshot().status, BACKEND_WARMUP_STATUS.IDLE);
});

test('multiple concurrent mounts and StrictMode remounts deduplicate health requests cleanly', async () => {
  const clock = createFakeClock();
  let healthCalls = 0;
  let aborted = false;
  let resolveHealth;

  const controller = createBackendWarmupController({
    now: clock.now,
    setTimer: clock.setTimer,
    clearTimer: clock.clearTimer,
    abortGraceMs: 50,
    checkHealth: (signal) => {
      healthCalls += 1;
      return new Promise((resolve, reject) => {
        signal.addEventListener('abort', () => {
          aborted = true;
          reject({ code: 'ERR_CANCELED' });
        });
        resolveHealth = resolve;
      });
    },
  });

  const sub1States = [];
  const sub2States = [];
  const unsub1 = controller.subscribe((s) => sub1States.push(s.status));
  const p1 = controller.start();

  // Simulate React StrictMode unmount followed immediately by remount inside abortGraceMs
  unsub1();
  const unsub2 = controller.subscribe((s) => sub2States.push(s.status));
  const p2 = controller.start();

  assert.equal(healthCalls, 1);
  assert.equal(aborted, false);
  await clock.advanceBy(60);
  assert.equal(aborted, false);

  resolveHealth({ data: { status: 'UP' } });
  await Promise.all([p1, p2]);

  assert.equal(healthCalls, 1);
  assert.equal(sub2States.at(-1), BACKEND_WARMUP_STATUS.READY);
  unsub2();
});

test('isRetryableWarmupError classifies timeouts, 5xx, network errors vs client/abort errors safely', () => {
  assert.equal(isRetryableWarmupError({ code: 'ERR_CANCELED' }), false);
  assert.equal(isRetryableWarmupError({ name: 'AbortError' }), false);
  assert.equal(isRetryableWarmupError({ response: { status: 404 } }), false);
  assert.equal(isRetryableWarmupError({ code: 'ECONNABORTED' }), true);
  assert.equal(isRetryableWarmupError({ response: { status: 502 } }), true);
  assert.equal(isRetryableWarmupError({ response: { status: 503 } }), true);
  assert.equal(isRetryableWarmupError({ message: 'Network Error' }), true);
});

test('LoginPage, RegisterPage, ServerConnectionBanner, and responsive CSS enforce safe pre-warming UX', () => {
  const loginJsx = fs.readFileSync(loginJsxPath, 'utf8');
  const registerJsx = fs.readFileSync(registerJsxPath, 'utf8');
  const bannerJsx = fs.readFileSync(bannerJsxPath, 'utf8');
  const css = fs.readFileSync(cssPath, 'utf8');

  // LoginPage wires useBackendWarmup, renders banner, guards submit, preserves login errors, never disables inputs
  assert.ok(loginJsx.includes('useBackendWarmup()'));
  assert.ok(loginJsx.includes('<ServerConnectionBanner'));
  assert.ok(loginJsx.includes('if (!isServerReady || submitting)'));
  assert.ok(loginJsx.includes('disabled={!isServerReady || submitting}'));
  assert.ok(loginJsx.includes("extractApiError(err, 'Invalid email or password.')"));
  assert.equal(loginJsx.includes('disabled={submitting}\n            autoComplete'), false);

  // RegisterPage wires useBackendWarmup cleanly as well
  assert.ok(registerJsx.includes('useBackendWarmup()'));
  assert.ok(registerJsx.includes('<ServerConnectionBanner'));
  assert.ok(registerJsx.includes('if (!isServerReady || submitting)'));
  assert.ok(registerJsx.includes('disabled={!isServerReady || submitting}'));

  // Accessible status banner uses <progress> and button type="button"
  assert.ok(bannerJsx.includes('type="button"'));
  assert.ok(bannerJsx.includes('<progress className="server-progress"'));
  assert.ok(bannerJsx.includes('role="status"'));
  assert.ok(bannerJsx.includes('role="alert"'));

  // Mobile & desktop responsive rules prevent horizontal overflow
  assert.match(css, /\.server-status-row\s*\{[\s\S]*flex-wrap:\s*wrap;/);
  assert.match(css, /\.server-status-text\s*\{[\s\S]*min-width:\s*0;[\s\S]*overflow-wrap:\s*break-word;/);
  assert.match(css, /\.server-progress\s*\{[\s\S]*width:\s*100%;/);
});
