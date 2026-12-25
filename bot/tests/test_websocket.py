import pytest

from fake_stream import CLOSE, PING, PONG, FakeStream, frame
from referral_hunter.websocket import WebSocketError, read_messages


@pytest.fixture
def serve():
    servers = []

    def start(*sessions, **options) -> FakeStream:
        servers.append(FakeStream(*sessions, **options))
        return servers[-1]

    yield start
    for server in servers:
        server.close()


@pytest.mark.parametrize("size", [0, 5, 125, 126, 300, 65_535, 65_536, 200_000])
def test_reads_messages_of_any_length(serve, size):
    server = serve([frame("я" + "a" * size), frame("next"), frame(b"", CLOSE)])
    assert list(read_messages(server.url)) == ["я" + "a" * size, "next"]


def test_answers_ping_and_closes_politely(serve):
    server = serve([frame(b"are you here", PING), frame("hi"), frame(b"\x03\xe8", CLOSE)])
    assert list(read_messages(server.url)) == ["hi"]
    assert server.received == [(PONG, b"are you here"), (CLOSE, b"\x03\xe8")]


def test_joins_parts_even_with_ping_between_them(serve):
    whole = "промокод".encode()
    first, second, last = frame(whole[:3], final=False), frame(whole[3:9], 0, False), frame(whole[9:], 0)
    server = serve([first, frame(b"", PING), second, last, frame(b"", CLOSE)])
    assert list(read_messages(server.url)) == ["промокод"]


def test_asks_for_the_given_path(serve):
    server = serve([frame(b"", CLOSE)])
    list(read_messages(server.url + "/stream?kinds=commit&cursor=1"))
    assert server.paths == ["/stream?kinds=commit&cursor=1"]


@pytest.mark.parametrize(
    "broken",
    [
        [frame("hello")[:4]],  # связь оборвалась посреди сообщения
        [],  # сервер закрыл связь, не попрощавшись
        [b"\xc1\x01a"],  # сжатие, о котором не договаривались
        [b"\x81\x81\0\0\0\0a"],  # маска от сервера запрещена
        [b"\x81\x7f" + (10**12).to_bytes(8)],  # столько не поместится в память
        [b"\x89\x7e\x01\x00" + b"a" * 256],  # служебные кадры такими длинными не бывают
    ],
)
def test_broken_stream_is_an_error(serve, broken):
    with pytest.raises(WebSocketError):
        list(read_messages(serve(broken).url))


def test_messages_before_the_break_are_not_lost(serve):
    got = []
    with pytest.raises(WebSocketError):
        for message in read_messages(serve([frame("one"), frame("two")]).url):
            got.append(message)
    assert got == ["one", "two"]


def test_refusal_is_an_error(serve):
    with pytest.raises(WebSocketError, match="403"):
        list(read_messages(serve(status="403 Forbidden").url))


def test_answer_from_someone_else_is_an_error(serve):
    server = serve([frame("hi")])
    server.wrong_key = True
    with pytest.raises(WebSocketError, match="не тот сервер"):
        list(read_messages(server.url))


def test_long_silence_is_an_error(serve):
    with pytest.raises(WebSocketError):
        list(read_messages(serve(hold=5).url, timeout=0.2))


def test_no_internet_is_an_error():
    with pytest.raises(WebSocketError):
        list(read_messages("ws://127.0.0.1:1"))


def test_error_of_the_reader_is_not_hidden(serve):
    with pytest.raises(OSError, match="диск"):
        for _ in read_messages(serve([frame("one"), frame("two")]).url):
            raise OSError("диск")
