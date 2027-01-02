import apiClient, { DEFAULT_REQUEST_TIMEOUT_MS } from '../api/client.js';

export const BACKEND_WARMUP_STATUS = {
  IDLE: 'idle',
  CONNECTING: 'connecting',
  SLOW: 'slow',
  READY: 'ready',
  UNAVAILABLE: 'unavailable',
};

export const BACKEND_WARMUP_MESSAGES = {
  [BACKEND_WARMUP_STATUS.IDLE]: '',
  [BACKEND_WARMUP_STATUS.CONNECTING]: 'Connecting to AgriConnect server...',
  [BACKEND_WARMUP_STATUS.SLOW]: 'Server connection is taking longer than expected. Please wait.',
  [BACKEND_WARMUP_STATUS.READY]: 'Server is ready. You can sign in.',
  [BACKEND_WARMUP_STATUS.UNAVAILABLE]: 'Unable to connect to AgriConnect server right now. Please try again.',
};

export const DEFAULT_WARMUP_CONFIG = {
  slowThresholdMs: 4000,
  requestTimeoutMs: DEFAULT_REQUEST_TIMEOUT_MS,
  retryDelayMs: 2500,
  maxColdStartAttempts: 11,
  networkRetryLimit: 3,
  warmTtlMs: 30000,
  abortGraceMs: 50,
};

export function getBackendWarmupMessage(status) {
  return BACKEND_WARMUP_MESSAGES[status] ?? '';
}

export function isAbortLikeError(error) {
  return (
    error?.code === 'ERR_CANCELED' ||
    error?.name === 'AbortError' ||
    error?.name === 'CanceledError'
  );
}

export function isTimeoutLikeError(error) {
  if (error?.code === 'ECONNABORTED' || error?.code === 'ETIMEDOUT') {
    return true;
  }
  return (
    typeof error?.message === 'string' &&
    error.message.toLowerCase().includes('timeout')
  );
}

export function isRetryableWarmupError(error) {
  if (!error || isAbortLikeError(error)) {
    return false;
  }
  if (isTimeoutLikeError(error)) {
    return true;
  }
  const status = error?.response?.status;
  if (typeof status === 'number') {
    return status === 408 || status === 429 || status >= 500;
  }
  // No HTTP response (e.g., transient network/CORS failure during edge wake-up)
  return true;
}

/**
 * Creates a single-flight, subscriber-aware controller that pre-warms GET /api/health.
 * Keeps ordinary API timeouts unchanged while tolerating Render Free-tier cold starts.
 */
export function createBackendWarmupController(options = {}) {
  const config = { ...DEFAULT_WARMUP_CONFIG, ...options };
  const checkHealth =
    config.checkHealth ||
    ((signal, timeoutMs) => apiClient.get('/health', { signal, timeout: timeoutMs }));
  const now = config.now || (() => Date.now());
  const setTimer = config.setTimer || ((fn, ms) => globalThis.setTimeout(fn, ms));
  const clearTimer = config.clearTimer || ((id) => globalThis.clearTimeout(id));

  const listeners = new Set();
  let state = {
    status: BACKEND_WARMUP_STATUS.IDLE,
    message: getBackendWarmupMessage(BACKEND_WARMUP_STATUS.IDLE),
    attempt: 0,
  };
  let lastVerifiedAt = null;
  let inFlightPromise = null;
  let runToken = 0;
  let activeAbortController = null;
  let slowTimerId = null;
  let retryTimerId = null;
  let pendingAbortTimerId = null;

  function emit() {
    for (const listener of listeners) {
      listener(state);
    }
  }

  function setState(nextStatus, attempt = state.attempt) {
    const nextMessage = getBackendWarmupMessage(nextStatus);
    if (
      state.status === nextStatus &&
      state.message === nextMessage &&
      state.attempt === attempt
    ) {
      return;
    }
    state = {
      status: nextStatus,
      message: nextMessage,
      attempt,
    };
    emit();
  }

  function clearSlowTimer() {
    if (slowTimerId !== null) {
      clearTimer(slowTimerId);
      slowTimerId = null;
    }
  }

  function clearRetryTimer() {
    if (retryTimerId !== null) {
      clearTimer(retryTimerId);
      retryTimerId = null;
    }
  }

  function clearPendingAbortTimer() {
    if (pendingAbortTimerId !== null) {
      clearTimer(pendingAbortTimerId);
      pendingAbortTimerId = null;
    }
  }

  function abortActiveRun() {
    runToken += 1;
    clearSlowTimer();
    clearRetryTimer();
    if (activeAbortController) {
      activeAbortController.abort();
      activeAbortController = null;
    }
    inFlightPromise = null;
    if (state.status !== BACKEND_WARMUP_STATUS.READY) {
      state = {
        status: BACKEND_WARMUP_STATUS.IDLE,
        message: getBackendWarmupMessage(BACKEND_WARMUP_STATUS.IDLE),
        attempt: 0,
      };
    }
  }

  function isRecentlyVerified() {
    return (
      lastVerifiedAt !== null &&
      config.warmTtlMs > 0 &&
      now() - lastVerifiedAt < config.warmTtlMs
    );
  }

  function waitWithAbort(ms, token) {
    return new Promise((resolve) => {
      if (ms <= 0) {
        resolve(token === runToken);
        return;
      }
      clearRetryTimer();
      retryTimerId = setTimer(() => {
        retryTimerId = null;
        resolve(token === runToken);
      }, ms);
    });
  }

  async function executeWarmupLoop(token) {
    let coldAttempts = 0;
    let hardNetworkFailures = 0;

    clearSlowTimer();
    slowTimerId = setTimer(() => {
      slowTimerId = null;
      if (token === runToken && state.status === BACKEND_WARMUP_STATUS.CONNECTING) {
        setState(BACKEND_WARMUP_STATUS.SLOW, state.attempt);
      }
    }, config.slowThresholdMs);

    while (token === runToken) {
      coldAttempts += 1;
      if (state.status !== BACKEND_WARMUP_STATUS.SLOW) {
        setState(BACKEND_WARMUP_STATUS.CONNECTING, coldAttempts);
      } else {
        setState(BACKEND_WARMUP_STATUS.SLOW, coldAttempts);
      }

      const attemptController = new AbortController();
      activeAbortController = attemptController;

      try {
        const response = await checkHealth(attemptController.signal, config.requestTimeoutMs);
        if (token !== runToken) {
          return state;
        }
        const reportedStatus = response?.data?.status;
        if (reportedStatus === 'DOWN') {
          throw new Error('Backend reported DOWN status');
        }

        clearSlowTimer();
        clearRetryTimer();
        activeAbortController = null;
        lastVerifiedAt = now();
        setState(BACKEND_WARMUP_STATUS.READY, coldAttempts);
        return state;
      } catch (error) {
        activeAbortController = null;
        if (token !== runToken || isAbortLikeError(error)) {
          return state;
        }

        const retryable = isRetryableWarmupError(error);
        const isHardNetworkError =
          retryable && !isTimeoutLikeError(error) && !error?.response;
        if (isHardNetworkError) {
          hardNetworkFailures += 1;
        } else {
          hardNetworkFailures = 0;
        }

        const exceededHardNetworkLimit =
          isHardNetworkError && hardNetworkFailures >= config.networkRetryLimit;
        const exceededColdStartLimit = coldAttempts >= config.maxColdStartAttempts;

        if (!retryable || exceededHardNetworkLimit || exceededColdStartLimit) {
          clearSlowTimer();
          clearRetryTimer();
          setState(BACKEND_WARMUP_STATUS.UNAVAILABLE, coldAttempts);
          return state;
        }

        setState(BACKEND_WARMUP_STATUS.SLOW, coldAttempts);
        const shouldContinue = await waitWithAbort(config.retryDelayMs, token);
        if (!shouldContinue) {
          return state;
        }
      }
    }

    return state;
  }

  function start({ force = false } = {}) {
    clearPendingAbortTimer();

    if (!force && isRecentlyVerified()) {
      if (state.status !== BACKEND_WARMUP_STATUS.READY) {
        setState(BACKEND_WARMUP_STATUS.READY, state.attempt);
      }
      return Promise.resolve(state);
    }

    if (!force && inFlightPromise) {
      return inFlightPromise;
    }

    if (force) {
      lastVerifiedAt = null;
      abortActiveRun();
    }

    const token = ++runToken;
    const currentRun = executeWarmupLoop(token).finally(() => {
      if (inFlightPromise === currentRun) {
        inFlightPromise = null;
      }
    });
    inFlightPromise = currentRun;
    return currentRun;
  }

  function retry() {
    return start({ force: true });
  }

  function invalidate() {
    lastVerifiedAt = null;
    if (!inFlightPromise && state.status === BACKEND_WARMUP_STATUS.READY) {
      setState(BACKEND_WARMUP_STATUS.IDLE, 0);
    }
  }

  function subscribe(listener) {
    clearPendingAbortTimer();
    listeners.add(listener);
    listener(state);

    return () => {
      listeners.delete(listener);
      if (listeners.size === 0) {
        if (config.abortGraceMs <= 0) {
          abortActiveRun();
        } else {
          clearPendingAbortTimer();
          pendingAbortTimerId = setTimer(() => {
            pendingAbortTimerId = null;
            if (listeners.size === 0) {
              abortActiveRun();
            }
          }, config.abortGraceMs);
        }
      }
    };
  }

  function getSnapshot() {
    return state;
  }

  return {
    start,
    retry,
    invalidate,
    subscribe,
    getSnapshot,
  };
}

export const backendWarmupController = createBackendWarmupController();
