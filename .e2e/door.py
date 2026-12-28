"""Writes down every connection that reaches this machine, with the address it came to and what it said."""
import socketserver, sys, time

class Door(socketserver.StreamRequestHandler):
    def handle(self):
        self.request.settimeout(2)
        try:
            tag = self.rfile.readline().decode(errors="replace").strip()
        except OSError:
            tag = "?"
        with open("out/door.txt", "a") as log:
            log.write(f"{time.time():.2f} {tag}\n")

class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True

Server(("0.0.0.0", 9099), Door).serve_forever()
