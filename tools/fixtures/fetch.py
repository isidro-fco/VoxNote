#!/usr/bin/env python3
"""Downloads the WER fixtures listed in fixtures.json into cache/.

For each fixture it writes cache/<id>.wav (16 kHz mono, cut to start_ms..end_ms so only the
part covered by the reference is scored) and cache/<id>.txt (the reference text). Audio is
checked against its SHA-256. Needs ffmpeg on the PATH. Standard library only.

    python3 tools/fixtures/fetch.py
"""
import hashlib
import html
import json
import pathlib
import re
import subprocess
import sys
import urllib.request

HERE = pathlib.Path(__file__).resolve().parent
CACHE = HERE / "cache"


def download(url: str) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": "voxnote-fixtures"})
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read()


def reference_text(page: bytes) -> str:
    """The fable body on an edyd.com page: between the "FÁBULAS DE ESOPO" header and the footer."""
    text = page.decode("latin-1")
    text = re.sub(r"(?s)<script.*?</script>|<style.*?</style>", " ", text)
    text = html.unescape(re.sub(r"<[^>]+>", " ", text))
    text = re.sub(r"\s+", " ", text)
    match = re.search(r"FÁBULAS DE ESOPO (.*?) Copyright", text)
    if not match:
        raise ValueError("reference text not found on the page")
    return match.group(1).replace("--", "").strip()


def main() -> int:
    manifest = json.loads((HERE / "fixtures.json").read_text(encoding="utf-8"))
    CACHE.mkdir(exist_ok=True)
    for fx in manifest["fixtures"]:
        wav = CACHE / f"{fx['id']}.wav"
        txt = CACHE / f"{fx['id']}.txt"
        if wav.exists() and txt.exists():
            print(f"ok      {fx['id']}")
            continue
        audio = download(fx["audio_url"])
        digest = hashlib.sha256(audio).hexdigest()
        if digest != fx["audio_sha256"]:
            print(f"FAILED  {fx['id']}: SHA-256 {digest} does not match", file=sys.stderr)
            return 1
        source = CACHE / f"{fx['id']}.source"
        source.write_bytes(audio)
        subprocess.run(
            ["ffmpeg", "-loglevel", "error", "-y",
             "-ss", f"{fx['start_ms'] / 1000:.3f}", "-to", f"{fx['end_ms'] / 1000:.3f}",
             "-i", str(source), "-ac", "1", "-ar", "16000", "-c:a", "pcm_s16le", str(wav)],
            check=True,
        )
        source.unlink()
        txt.write_text(reference_text(download(fx["reference_url"])) + "\n", encoding="utf-8")
        print(f"fetched {fx['id']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
