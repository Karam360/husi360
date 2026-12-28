"""Accepts connections on 9100 and keeps them open without a word."""
import socket, threading, time
s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); s.bind(("0.0.0.0", 9100)); s.listen(512)
held = []
while True:
    held.append(s.accept())
