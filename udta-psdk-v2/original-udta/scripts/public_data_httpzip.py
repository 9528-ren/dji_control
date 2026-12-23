"""Read selected members from public ZIP archives using verified HTTP ranges."""
from __future__ import annotations

import io
import struct
import threading
import time
import zipfile
import zlib

import requests


class HTTPZip(io.RawIOBase):
    def __init__(self, url, size):
        self.public_url = url
        self.size = size
        self.position = 0
        self.local = threading.local()
        response = requests.get(url, headers={"Range": "bytes=0-0"}, timeout=(15, 60))
        response.raise_for_status()
        if response.status_code != 206 or len(response.content) != 1:
            raise ValueError("Archive server must support byte ranges")
        self.url = response.url
        self.archive = zipfile.ZipFile(self)

    def seekable(self):
        return True

    def tell(self):
        return self.position

    def seek(self, offset, whence=0):
        self.position = offset if whence == 0 else self.position + offset if whence == 1 else self.size + offset
        return self.position

    def read(self, size=-1):
        size = self.size - self.position if size < 0 else min(size, self.size - self.position)
        if size <= 0:
            return b""
        data = self.range(self.position, self.position + size - 1)
        self.position += len(data)
        return data

    def range(self, start, end):
        end = min(end, self.size - 1)
        if not hasattr(self.local, "session"):
            self.local.session = requests.Session()
        for attempt in range(5):
            try:
                response = self.local.session.get(self.url, headers={"Range": f"bytes={start}-{end}"},
                                                  timeout=(15, 90))
                response.raise_for_status()
                if response.status_code != 206 or response.headers.get("Content-Range", "").split('/')[0] != f"bytes {start}-{end}":
                    raise ValueError("Unexpected range response")
                data = response.content
                if len(data) != end - start + 1:
                    raise ValueError("Incomplete range response")
                return data
            except (requests.RequestException, ValueError):
                if attempt == 4:
                    raise
                time.sleep(1 + attempt)

    def member(self, info):
        data = self.range(info.header_offset, info.header_offset + info.compress_size + 4095)
        values = struct.unpack("<4s5H3L2H", data[:30])
        if values[0] != b"PK\x03\x04":
            raise ValueError("Invalid ZIP member header")
        offset = 30 + values[-2] + values[-1]
        compressed = data[offset:offset + info.compress_size]
        if len(compressed) != info.compress_size:
            raise ValueError("Invalid compressed member size")
        output = zlib.decompress(compressed, -15) if info.compress_type == zipfile.ZIP_DEFLATED else compressed
        if info.compress_type not in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED):
            raise ValueError("Unsupported compression")
        if len(output) != info.file_size or zlib.crc32(output) & 0xffffffff != info.CRC:
            raise ValueError("ZIP size/CRC check failed")
        return output
