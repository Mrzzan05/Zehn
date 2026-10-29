"""
tests/support/stub_llm_server.py

In-process stub of an OpenAI-compatible chat-completions server, for testing
HTTP providers without a model.

It binds 127.0.0.1 on a free port, records every request it receives (before
it starts to answer, so a request the client gave up on is still recorded),
and answers from an ordered script. Each call consumes exactly one scripted
response; an extra call is answered with HTTP 500 so an unintended retry
fails loudly instead of silently reusing an entry.

It has no dependency on anything in ``reality``.
"""

import json
import threading
import time
from dataclasses import dataclass
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any

__all__ = ["StubLLMServer", "RecordedRequest", "chat_completion"]


@dataclass(frozen=True)
class RecordedRequest:
    method: str
    path: str
    headers: dict[str, str]  # lower-cased names
    body: bytes

    def json(self) -> Any:
        return json.loads(self.body.decode("utf-8"))


@dataclass(frozen=True)
class _Scripted:
    status: int
    body: bytes
    content_type: str
    delay: float


def chat_completion(content: Any, *, finish_reason: str = "stop", **message_extra: Any) -> dict[str, Any]:
    """The smallest chat-completion body a real server would send."""
    message = {"role": "assistant", "content": content, **message_extra}
    return {"choices": [{"index": 0, "message": message, "finish_reason": finish_reason}]}


class StubLLMServer:
    def __init__(self) -> None:
        self.requests: list[RecordedRequest] = []
        self._script: list[_Scripted] = []
        self._lock = threading.Lock()
        self._server: ThreadingHTTPServer | None = None
        self._thread: threading.Thread | None = None

    # -- scripting ---------------------------------------------------------

    def add_json(self, body: Any, *, status: int = 200, delay: float = 0.0) -> "StubLLMServer":
        return self._add(json.dumps(body, ensure_ascii=False).encode("utf-8"), status, "application/json", delay)

    def add_raw(
        self,
        body: "bytes | str",
        *,
        status: int = 200,
        content_type: str = "application/json",
        delay: float = 0.0,
    ) -> "StubLLMServer":
        data = body.encode("utf-8") if isinstance(body, str) else body
        return self._add(data, status, content_type, delay)

    def _add(self, body: bytes, status: int, content_type: str, delay: float) -> "StubLLMServer":
        self._script.append(_Scripted(status, body, content_type, delay))
        return self

    # -- lifecycle ---------------------------------------------------------

    @property
    def base_url(self) -> str:
        assert self._server is not None, "the stub server is not running"
        return f"http://127.0.0.1:{self._server.server_address[1]}/v1"

    def __enter__(self) -> "StubLLMServer":
        stub = self

        class Handler(BaseHTTPRequestHandler):
            def _respond(self) -> None:
                length = int(self.headers.get("Content-Length") or 0)
                body = self.rfile.read(length) if length else b""
                headers = {name.lower(): value for name, value in self.headers.items()}
                with stub._lock:
                    stub.requests.append(RecordedRequest(self.command, self.path, headers, body))
                    index = len(stub.requests) - 1
                    scripted = stub._script[index] if index < len(stub._script) else None
                if scripted is None:
                    scripted = _Scripted(500, b"stub script exhausted", "text/plain", 0.0)
                if scripted.delay:
                    time.sleep(scripted.delay)
                try:
                    self.send_response(scripted.status)
                    self.send_header("Content-Type", scripted.content_type)
                    self.send_header("Content-Length", str(len(scripted.body)))
                    self.end_headers()
                    self.wfile.write(scripted.body)
                except OSError:
                    pass  # the client gave up (timeout test); nothing to report

            do_POST = _respond
            do_GET = _respond

            def log_message(self, *args: Any) -> None:
                pass

        self._server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self._server.daemon_threads = True  # a sleeping handler must not block shutdown
        # A short poll interval keeps shutdown() from adding half a second to every test.
        self._thread = threading.Thread(
            target=self._server.serve_forever, kwargs={"poll_interval": 0.01}, daemon=True
        )
        self._thread.start()
        return self

    def __exit__(self, *exc_info: Any) -> None:
        assert self._server is not None and self._thread is not None
        self._server.shutdown()
        self._server.server_close()
        self._thread.join(timeout=5)
