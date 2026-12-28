#!/usr/bin/env python3
"""hearing.py: turns what the kitchen says into words, on the NUC, so none of it leaves the house.

POST /v1/hear with a WAV (16-bit mono) answers {"text", "no_speech", "ms"}. A quick model hears everything; what
names Greg or sounds like a request is heard again by a better one. ?quick=1 or ?careful=1 asks for just one of them. Nothing is kept: not the sound, not the
words, not a log of either. Only Sentinel and this machine may ask (HEARING_ALLOW).

Groq's free plan did this before, 100 times a day; a kitchen uses that up by lunch (2026-12-27).
"""
import http.server
import io
import json
import os
import re
import threading
import time
import wave

import numpy as np
from faster_whisper import WhisperModel

PORT = int(os.environ.get("HEARING_PORT", "8010"))
ALLOW = set(os.environ.get("HEARING_ALLOW", "127.0.0.1,100.82.64.110,192.168.1.207").split(","))
MAX_BYTES = 32000 * 31  # half a minute
QUICK, CAREFUL = (WhisperModel(m, device="cpu", compute_type="int8", cpu_threads=4) for m in ("base.en", "small.en"))
NAME = re.compile(r"\b(?:gre+gg?|greig|craig)\b", re.I)
one = threading.Lock()  # two at once are both slower than one after the other
# The quick one sometimes drops a "Greg" off the front, so whatever starts like a request is worth a second listen.
ASK = re.compile(r"^\W*(?:what|who|when|where|why|how|which|is|are|do|does|did|can|could|will|would|set|start|stop|cancel|turn|play|pause|show|open|add|put|remind|tell|print|find|call|we're|we are)\b", re.I)


def samples(wav):
    with wave.open(io.BytesIO(wav)) as w:
        rate, wide, sound = w.getframerate(), w.getsampwidth(), w.readframes(w.getnframes())
        if wide != 2 or w.getnchannels() != 1:
            raise ValueError("16-bit mono only")
    s = np.frombuffer(sound, dtype="<i2").astype(np.float32) / 32768
    if rate != 16000:
        s = np.interp(np.arange(0, len(s), rate / 16000), np.arange(len(s)), s).astype(np.float32)
    return np.pad(s, (8000, 4000))  # a word right at the edge gets lost without a little quiet around it


def listen(model, sound):
    parts = list(model.transcribe(sound, language="en", beam_size=1, temperature=0.0, hotwords="Greg", condition_on_previous_text=False, without_timestamps=True)[0])
    return " ".join(p.text.strip() for p in parts).strip(), round(max((p.no_speech_prob for p in parts), default=1.0), 3)


def words(wav, careful=False, quick=False):
    began, sound = time.time(), samples(wav)
    with one:
        text, no_speech = listen(CAREFUL if careful else QUICK, sound)
        if no_speech < 0.6 and not careful and not quick and (NAME.search(text) or ASK.search(text)):
            again = listen(CAREFUL, sound)
            # The better ear decides what was said; the quick one's "Greg" still counts if the other dropped it.
            text, no_speech = again if NAME.search(again[0]) or not NAME.search(text) else (text, no_speech)
    return {"text": text, "no_speech": no_speech, "ms": int((time.time() - began) * 1000)}


class Hear(http.server.BaseHTTPRequestHandler):
    def answer(self, code, value):
        body = json.dumps(value).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        self.answer(200, {"ok": True}) if self.path == "/health" else self.answer(404, {})

    def do_POST(self):
        if self.client_address[0] not in ALLOW:
            return self.answer(403, {"error": "Only the wall's own server may ask."})
        size = int(self.headers.get("Content-Length", 0))
        if self.path.split("?")[0] != "/v1/hear" or not 44 < size <= MAX_BYTES:
            return self.answer(400, {"error": "Send a WAV of up to half a minute."})
        try:
            self.answer(200, words(self.rfile.read(size), self.path.endswith("careful=1"), self.path.endswith("quick=1")))
        except Exception as e:
            print(f"[hearing] {type(e).__name__}", flush=True)
            self.answer(500, {"error": "That could not be heard."})

    def log_message(self, *a):
        pass


if __name__ == "__main__":
    http.server.ThreadingHTTPServer(("0.0.0.0", PORT), Hear).serve_forever()
