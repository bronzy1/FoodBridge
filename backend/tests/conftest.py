import os
import tempfile
from pathlib import Path
import pytest

_TEST_DB_DIR = tempfile.TemporaryDirectory(prefix="foodbridge_pytest_")
os.environ["DATABASE_URL"] = f"sqlite+aiosqlite:///{(Path(_TEST_DB_DIR.name) / 'test_foodbridge.db').as_posix()}"


@pytest.fixture(scope="session", autouse=True)
def _cleanup_test_db_dir():
    yield
    _TEST_DB_DIR.cleanup()


@pytest.fixture(autouse=True)
async def _dispose_async_engine_per_test():
    yield
    from backend.app.core.database import engine
    await engine.dispose()


@pytest.fixture(autouse=True)
def _reset_rate_limiter_per_test():
    from backend.app.core.rate_limit import RATE_LIMITER
    RATE_LIMITER.reset()
    yield
    RATE_LIMITER.reset()
