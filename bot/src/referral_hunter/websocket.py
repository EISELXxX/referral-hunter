"""Маленький клиент WebSocket: только читает. Устройство кадров описано в RFC 6455."""

import base64
import hashlib
import os
import socket
import ssl
from collections.abc import Iterator
from typing import BinaryIO
from urllib.parse import urlsplit

_MAGIC = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"  # задано стандартом
_CLOSE, _PING, _PONG = 8, 9, 10
_MAX_MESSAGE = 16 * 1024 * 1024


class WebSocketError(Exception):
    """Связь не установилась или оборвалась."""


def read_messages(url: str, timeout: float = 60) -> Iterator[str]:
    """Отдаёт сообщения, пока сервер не попрощается. Обрыв и молчание дольше timeout - ошибка."""
    parts = urlsplit(url)
    secure = parts.scheme == "wss"
    port = parts.port or (443 if secure else 80)
    try:
        connection = socket.create_connection((parts.hostname, port), timeout)
        if secure:
            connection = ssl.create_default_context().wrap_socket(connection, server_hostname=parts.hostname)
        with connection, connection.makefile("rb") as stream:
            _shake_hands(connection, stream, parts.netloc, f"{parts.path or '/'}?{parts.query}".rstrip("?"))
            yield from _messages(connection, stream)
    except OSError as error:
        raise WebSocketError(f"нет связи с {parts.hostname}: {error}") from error


def _shake_hands(connection: socket.socket, stream: BinaryIO, host: str, path: str) -> None:
    key = base64.b64encode(os.urandom(16)).decode()
    connection.sendall(
        f"GET {path} HTTP/1.1\r\nHost: {host}\r\nUser-Agent: feed-reader/1.0\r\n"
        "Upgrade: websocket\r\nConnection: Upgrade\r\n"
        f"Sec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\n\r\n".encode()
    )
    lines = [line.decode("latin-1") for line in iter(lambda: stream.readline().strip(), b"")]
    status = lines[0] if lines else "пустой ответ"
    if " 101" not in status:
        raise WebSocketError(f"сервер отказал: {status}")
    headers = {name.lower(): value.strip() for name, _, value in (line.partition(":") for line in lines[1:])}
    proof = base64.b64encode(hashlib.sha1((key + _MAGIC).encode()).digest()).decode()
    if headers.get("sec-websocket-accept") != proof:
        raise WebSocketError("ответил не тот сервер")


def _messages(connection: socket.socket, stream: BinaryIO) -> Iterator[str]:
    message = bytearray()
    while True:
        first, second = _exactly(stream, 2)
        kind, size = first & 0x0F, second & 0x7F
        if size == 126:
            size = int.from_bytes(_exactly(stream, 2))
        elif size == 127:
            size = int.from_bytes(_exactly(stream, 8))
        limit = 125 if kind >= _CLOSE else _MAX_MESSAGE - len(message)
        # Сжатия мы не просили, а маску ставит только клиент.
        if first & 0x70 or second & 0x80 or size > limit:
            raise WebSocketError("сервер прислал непонятные данные")

        data = _exactly(stream, size)
        if kind == _PING:
            _send(connection, _PONG, data)
        elif kind == _CLOSE:
            _send(connection, _CLOSE, data)
            return
        elif kind < _CLOSE:
            message += data
            if first & 0x80:  # последняя часть сообщения
                yield message.decode("utf-8", errors="replace")
                message.clear()


def _exactly(stream: BinaryIO, size: int) -> bytes:
    data = stream.read(size)
    if len(data) < size:
        raise WebSocketError("связь оборвалась")
    return data


def _send(connection: socket.socket, kind: int, data: bytes) -> None:
    # Стандарт требует, чтобы клиент скрывал данные случайной маской.
    mask = os.urandom(4)
    hidden = bytes(byte ^ mask[i % 4] for i, byte in enumerate(data))
    connection.sendall(bytes([0x80 | kind, 0x80 | len(data)]) + mask + hidden)
