import { useCallback, useEffect, useState } from 'react';
import { backendWarmupController } from '../utils/backendWarmup.js';

export function useBackendWarmup(controller = backendWarmupController) {
  const [warmupState, setWarmupState] = useState(() => controller.getSnapshot());

  useEffect(() => {
    const unsubscribe = controller.subscribe(setWarmupState);
    controller.start();
    return unsubscribe;
  }, [controller]);

  const retry = useCallback(() => controller.retry(), [controller]);
  const invalidate = useCallback(() => controller.invalidate(), [controller]);

  return {
    status: warmupState.status,
    message: warmupState.message,
    attempt: warmupState.attempt,
    retry,
    invalidate,
  };
}
