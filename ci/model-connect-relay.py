#!/usr/bin/env python3
"""CI-only TLS CONNECT relay for the disposable emulator's release download.

The emulator still performs the real in-app HTTPS requests and verifies TLS.
Only resolving/routing these public GitHub endpoints moves to the host.
"""
import select
import socket
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ALLOWED = {
    "github.com:443",
    "release-assets.githubusercontent.com:443",
    "objects.githubusercontent.com:443",
}


class Relay(BaseHTTPRequestHandler):
    def log_message(self, _fmt, *_args):
        # Never print the request URI or any headers.
        pass

    def do_CONNECT(self):
        if self.path not in ALLOWED:
            self.send_error(403)
            return
        host, _, _port = self.path.rpartition(":")
        try:
            upstream = socket.create_connection((host, 443), timeout=15)
        except OSError:
            self.send_error(502)
            return
        with upstream:
            self.send_response(200, "Connection established")
            self.end_headers()
            self.wfile.flush()
            streams = (self.connection, upstream)
            self.connection.settimeout(30)
            upstream.settimeout(30)
            try:
                while True:
                    ready, _, _ = select.select(streams, [], [], 30)
                    if not ready:
                        break
                    for source in ready:
                        data = source.recv(64 * 1024)
                        if not data:
                            return
                        (upstream if source is self.connection else self.connection).sendall(data)
            except OSError:
                pass


if __name__ == "__main__":
    with ThreadingHTTPServer(("127.0.0.1", int(sys.argv[1])), Relay) as server:
        server.serve_forever()
