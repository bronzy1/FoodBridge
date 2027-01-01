import time
from collections import deque
from threading import Lock
from typing import Dict

from fastapi import HTTPException, status


class SlidingWindowLimiter:
    """Small in-process rate limiter for abuse-prone endpoints."""

    def __init__(self) -> None:
        self._buckets: Dict[str, deque] = {}
        self._lock = Lock()

    def reset(self) -> None:
        with self._lock:
            self._buckets.clear()

    def check(self, key: str, limit: int, window_seconds: int) -> None:
        now = time.monotonic()
        cutoff = now - window_seconds
        with self._lock:
            bucket = self._buckets.get(key)
            if bucket is None:
                bucket = deque()
                self._buckets[key] = bucket
            while bucket and bucket[0] < cutoff:
                bucket.popleft()
            if len(bucket) >= limit:
                raise HTTPException(
                    status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                    detail="Too many requests. Please wait a moment and try again.",
                    headers={"Retry-After": str(window_seconds)},
                )
            bucket.append(now)
            if len(self._buckets) > 5000:
                oldest_key = next(iter(self._buckets))
                self._buckets.pop(oldest_key, None)


RATE_LIMITER = SlidingWindowLimiter()


def client_ip(request) -> str:
    if request is None or request.client is None:
        return "unknown"
    return request.client.host
