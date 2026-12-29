"""Serve exactly two QA artifacts on loopback; no directory listing or upload."""
from pathlib import Path
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import argparse
import json
import os
from urllib.parse import urlsplit


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--payload', type=Path, required=True)
    parser.add_argument('--feed', type=Path, required=True)
    parser.add_argument('--state', type=Path, required=True)
    args = parser.parse_args()
    files = {'/stable.json': args.feed.resolve(strict=True),
             '/payload.zip': args.payload.resolve(strict=True)}
    if args.state.exists():
        raise ValueError('Preserve the existing server receipt; choose a new state path')

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass

        def do_HEAD(self):
            self.serve(False)

        def do_GET(self):
            self.serve(True)

        def serve(self, body):
            file = files.get(urlsplit(self.path).path)
            if file is None:
                self.send_error(404)
                return
            self.send_response(200)
            self.send_header('Content-Type', 'application/json' if file == files['/stable.json'] else 'application/zip')
            self.send_header('Content-Length', str(file.stat().st_size))
            self.send_header('Cache-Control', 'no-store')
            self.end_headers()
            if body:
                try:
                    with file.open('rb') as stream:
                        while chunk := stream.read(65536):
                            self.wfile.write(chunk)
                except (BrokenPipeError, ConnectionResetError):
                    pass

    server = ThreadingHTTPServer(('127.0.0.1', 0), Handler)
    server.daemon_threads = True
    with args.state.open('x', encoding='utf-8') as stream:
        json.dump({'pid': os.getpid(), 'host': '127.0.0.1', 'port': server.server_port,
                   'routes': sorted(files)}, stream, indent=2)
    server.serve_forever()


if __name__ == '__main__':
    main()
