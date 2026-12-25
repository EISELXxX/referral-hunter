import pytest

from fake_telegram import TOKEN, FakeTelegram
from referral_hunter.store import Store
from referral_hunter.telegram import Telegram


@pytest.fixture
def fake():
    server = FakeTelegram()
    yield server
    server.close()


@pytest.fixture
def api(fake):
    return Telegram(TOKEN, base=fake.url, sleep=lambda _: None)


@pytest.fixture
def store(tmp_path):
    with Store(tmp_path / "found.db") as store:
        yield store
