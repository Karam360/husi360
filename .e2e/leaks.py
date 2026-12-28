"""Writes down every connection that reaches this machine without going through Qanat's server."""
import socketserver, time

class Leak(socketserver.StreamRequestHandler):
    def handle(self):
        self.request.settimeout(2)
        try:
            tag = self.rfile.readline().decode(errors="replace").strip()
        except OSError:
            tag = "?"
        with open("out/leaks.txt", "a") as log:
            log.write(f"{time.time():.2f} {tag}\n")

class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True

Server(("198.51.100.7", 9099), Leak).serve_forever()
