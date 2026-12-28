"""Threaded, bounded TLS handshakes for the new public web listener."""
import ssl
import threading
from http.server import ThreadingHTTPServer


class ThreadedTLSServer(ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self, address, handler, context, timeout=20):
        self.tls_context = context
        self.connection_timeout = timeout
        self.handshake_slots = threading.BoundedSemaphore(32)
        super().__init__(address, handler)

    def get_request(self):
        raw, address = super().get_request()
        try:
            raw.settimeout(10)
            secure = self.tls_context.wrap_socket(raw, server_side=True, do_handshake_on_connect=False)
            return secure, address
        except Exception:
            raw.close()
            raise

    def process_request(self, request, client_address):
        if not self.handshake_slots.acquire(False):
            self.shutdown_request(request)
            return
        try:
            super().process_request(request, client_address)
        except Exception:
            self.handshake_slots.release()
            raise

    def process_request_thread(self, request, client_address):
        try:
            request.do_handshake()
            request.settimeout(self.connection_timeout)
        except OSError:
            self.shutdown_request(request)
            return
        finally:
            self.handshake_slots.release()
        super().process_request_thread(request, client_address)
