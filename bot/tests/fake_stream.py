"""Поддельный сервер WebSocket: отдаёт заранее записанные кадры и помнит, что ему прислали."""

import base64
import hashlib
import json
import socket
import threading
from datetime import datetime

TEXT, CLOSE, PING, PONG = 1, 8, 9, 10
_MAGIC = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"


def frame(data: bytes | str, kind: int = TEXT, final: bool = True) -> bytes:
    data = data.encode() if isinstance(data, str) else data
    size = len(data)
    if size < 126:
        length = bytes([size])
    elif size < 65_536:
        length = bytes([126]) + size.to_bytes(2)
    else:
        length = bytes([127]) + size.to_bytes(8)
    return bytes([0x80 * final | kind]) + length + data


def event(text: str, at: datetime, rkey: str = "3abc", operation: str = "create", **record) -> bytes:
    """Событие потока Bluesky в том виде, в котором его присылает настоящий сервер."""
    payload = {
        "$type": "network.bsky.jetstream.subscribeEvents#commit",
        "did": "did:plc:abc123",
        "time": at.isoformat().replace("+00:00", "Z"),
        "operation": operation,
        "collection": "app.bsky.feed.post",
        "rkey": rkey,
    }
    if operation != "delete":
        payload["record"] = {"text": text, "createdAt": payload["time"], "langs": ["en"], **record}
    return frame(json.dumps({"$type": "message", "payload": payload}, ensure_ascii=False))


class FakeStream:
    """Каждое следующее подключение получает следующий набор кадров, потом связь обрывается."""

    def __init__(self, *sessions: list[bytes], status: str = "101 Switching Protocols", hold: float = 0):
        self.paths: list[str] = []
        self.received: list[tuple[int, bytes]] = []
        self.wrong_key = False
        self._sessions = list(sessions)
        self._status = status
        self._hold = threading.Event()
        self._hold_for = hold
        self._server = socket.create_server(("127.0.0.1", 0))
        self.url = f"ws://127.0.0.1:{self._server.getsockname()[1]}"
        threading.Thread(target=self._serve, daemon=True).start()

    def _serve(self) -> None:
        while True:
            try:
                connection, _ = self._server.accept()
            except OSError:
                return
            with connection, connection.makefile("rb") as stream:
                try:
                    self._talk(connection, stream)
                except OSError:
                    continue

    def _talk(self, connection: socket.socket, stream) -> None:
        lines = [line.decode() for line in iter(lambda: stream.readline().strip(), b"")]
        self.paths.append(lines[0].split()[1])
        headers = {name.lower(): value for name, _, value in (line.partition(": ") for line in lines[1:])}
        key = "чужой ключ" if self.wrong_key else headers["sec-websocket-key"]
        accept = base64.b64encode(hashlib.sha1((key + _MAGIC).encode()).digest()).decode()
        connection.sendall(
            f"HTTP/1.1 {self._status}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
            f"Sec-WebSocket-Accept: {accept}\r\n\r\n".encode()
        )
        for data in self._sessions.pop(0) if self._sessions else []:
            connection.sendall(data)
            if data[0] & 0x0F in (PING, CLOSE):
                self.received.append(self._read(stream))
        self._hold.wait(self._hold_for)

    @staticmethod
    def _read(stream) -> tuple[int, bytes]:
        head = stream.read(2)
        if len(head) < 2:  # клиент ушёл, не ответив
            return 0, b""
        first, second = head
        assert second & 0x80, "клиент обязан скрывать данные маской"
        mask, data = stream.read(4), stream.read(second & 0x7F)
        return first & 0x0F, bytes(b ^ mask[i % 4] for i, b in enumerate(data))

    def close(self) -> None:
        self._hold.set()
        self._server.close()
