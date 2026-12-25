"""Поддельный сервер Telegram: тесты работают без интернета и без настоящего токена."""

import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

TOKEN = "123:test-token"


class FakeTelegram:
    def __init__(self) -> None:
        self.calls: list[tuple[str, dict]] = []
        self.updates: list[dict] = []
        self.confirmed = 0
        self.files: dict[str, bytes] = {}
        self.failures: list[tuple[int, dict]] = []  # ответы-ошибки на следующие sendMessage
        self.revoked = False  # владелец сменил токен
        fake = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *_):
                pass

            def reply(self, status: int, body: bytes) -> None:
                self.send_response(status)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def do_GET(self):
                self.reply(200, fake.files[self.path.removeprefix(f"/file/bot{TOKEN}/")])

            def do_POST(self):
                params = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                prefix, _, method = self.path.rpartition("/")
                if prefix != f"/bot{TOKEN}" or fake.revoked:
                    status, answer = 401, {"ok": False, "error_code": 401, "description": "Unauthorized"}
                elif method == "sendMessage" and fake.failures:
                    status, answer = fake.failures.pop(0)
                else:
                    status, answer = 200, {"ok": True, "result": fake.answer(method, params)}
                    fake.calls.append((method, params))
                self.reply(status, json.dumps(answer).encode())

        self._server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.url = f"http://127.0.0.1:{self._server.server_port}"
        threading.Thread(target=self._server.serve_forever, args=(0.01,), daemon=True).start()

    def answer(self, method: str, params: dict):
        if method == "getMe":
            return {"id": 1, "is_bot": True, "username": "hunter_test_bot"}
        if method == "getUpdates":
            # Как настоящий: всё, что раньше offset, считается прочитанным и больше не приходит.
            self.confirmed = max(self.confirmed, params.get("offset", 0))
            return [u for u in self.updates if u["update_id"] >= self.confirmed]
        if method == "getFile":
            return {"file_path": params["file_id"]}
        return True

    def message(self, chat_id: int, text: str | None = None, **extra) -> dict:
        number = len(self.updates) + 1
        body = {"message_id": number, "chat": {"id": chat_id, "type": "private"}, **extra}
        if text is not None:
            body["text"] = text
        self.updates.append({"update_id": number, "message": body})
        return self.updates[-1]

    @property
    def sent(self) -> list[dict]:
        return [params for method, params in self.calls if method == "sendMessage"]

    def close(self) -> None:
        self._server.shutdown()
        self._server.server_close()
