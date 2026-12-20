#!/usr/bin/env python3
"""VoxNote ASR benchmark (ROADMAP §11.3, Fase 3).

Runs voxnote-asr over the WER fixtures (and optionally a long recording) for every combination of
model, device, threads, VAD and beam size, and reports RTF, load time, peak memory and WER.
Talks to the engine through the same JSON Lines protocol as the app (contracts/ipc).

Only the Python standard library is used. Examples:

    python3 tools/fixtures/fetch.py                       # fixtures into tools/fixtures/cache
    python3 tools/bench/bench.py                          # every installed model, every device
    python3 tools/bench/bench.py --models whisper-small-q5_1 --devices CPU --threads auto,2,4
    python3 tools/bench/bench.py --long /ruta/clase-16k.wav   # RTF on a real 1 h class
    python3 tools/bench/bench.py --self-test

WER is computed like app/src/test/java/dev/voxnote/quality/Wer.java: lowercase, punctuation
removed, single spaces, accents kept.
"""

from __future__ import annotations

import argparse
import datetime as dt
import itertools
import json
import os
import platform
import re
import subprocess
import sys
import threading
import time
import unicodedata
import uuid
import wave
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CATALOG = ROOT / "app/src/main/resources/dev/voxnote/models/models.json"
FIXTURES = ROOT / "tools/fixtures/cache"
PRESETS = [
    "windows-vulkan-release",
    "linux-vulkan-release",
    "windows-cpu-release",
    "linux-cpu-release",
    "linux-cpu-debug",
]
# ROADMAP §11.3 goals on the reference machine.
GOAL_RTF = {"balanced": 0.17, "max": 20 / 60}
GOAL_WER_BALANCED = 0.15


# --------------------------------------------------------------------------------------------
# WER (same rules as Wer.java)


def words(text: str) -> list[str]:
    t = unicodedata.normalize("NFC", text).lower()
    t = re.sub(r"[^\w\s]|_", " ", t).strip()
    return t.split() if t else []


def wer(reference: str, hypothesis: str) -> tuple[int, int]:
    """Returns (edits, reference words)."""
    ref, hyp = words(reference), words(hypothesis)
    prev = list(range(len(hyp) + 1))
    for i in range(1, len(ref) + 1):
        cur = [i] + [0] * len(hyp)
        for j in range(1, len(hyp) + 1):
            cur[j] = min(
                prev[j - 1] + (0 if ref[i - 1] == hyp[j - 1] else 1),
                prev[j] + 1,
                cur[j - 1] + 1,
            )
        prev = cur
    return prev[len(hyp)], len(ref)


def self_test() -> int:
    assert words("¡Hola, Mundo!  Ñandú") == ["hola", "mundo", "ñandú"]
    assert wer("la zorra y las uvas", "la zorra y las uvas") == (0, 5)
    assert wer("la zorra y las uvas", "la sorra las uvas verdes") == (3, 5)
    assert wer("", "algo") == (1, 0)
    print("self-test ok")
    return 0


# --------------------------------------------------------------------------------------------
# Engine


class Engine:
    """A voxnote-asr process spoken to over stdin/stdout."""

    def __init__(self, exe: Path):
        self.proc = subprocess.Popen(
            [str(exe)],
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
            cwd=str(exe.parent),
            text=True,
            encoding="utf-8",
            bufsize=1,
        )
        self.peak_mb = 0.0
        self._watch = threading.Thread(target=self._watch_memory, daemon=True)
        self._watch.start()

    def _watch_memory(self) -> None:
        status = Path(f"/proc/{self.proc.pid}/status")
        while self.proc.poll() is None:
            try:
                for line in status.read_text().splitlines():
                    if line.startswith("VmHWM:"):
                        self.peak_mb = max(self.peak_mb, int(line.split()[1]) / 1024)
            except OSError:
                return
            time.sleep(0.5)

    def send(self, cmd: str, **fields) -> str:
        msg_id = uuid.uuid4().hex[:12]
        self.proc.stdin.write(json.dumps({"v": 1, "id": msg_id, "cmd": cmd, **fields}) + "\n")
        self.proc.stdin.flush()
        return msg_id

    def events(self, msg_id: str):
        for line in self.proc.stdout:
            event = json.loads(line)
            if event.get("id") == msg_id:
                yield event
                if event["event"] in ("ready", "devices", "model_loaded", "done", "canceled",
                                      "error", "unloaded", "pong"):
                    return
        raise RuntimeError("voxnote-asr exited")

    def call(self, cmd: str, **fields) -> dict:
        *_, last = self.events(self.send(cmd, **fields))
        return last

    def close(self) -> None:
        try:
            self.send("shutdown")
            self.proc.wait(timeout=10)
        except Exception:  # noqa: BLE001 - best effort
            self.proc.kill()


def find_engine(explicit: str | None) -> Path:
    if explicit:
        return Path(explicit).resolve()
    exe = "voxnote-asr.exe" if os.name == "nt" else "voxnote-asr"
    for preset in PRESETS:
        candidate = ROOT / "engines/build" / preset / "asr" / exe
        if candidate.is_file():
            return candidate
    sys.exit("No se encontró voxnote-asr compilado; usa --engine")


def data_dir() -> Path:
    if os.environ.get("VOXNOTE_DATA"):
        return Path(os.environ["VOXNOTE_DATA"])
    if os.name == "nt":
        return Path(os.environ.get("LOCALAPPDATA", Path.home() / "AppData/Local")) / "VoxNote"
    base = os.environ.get("XDG_DATA_HOME") or str(Path.home() / ".local/share")
    return Path(base) / "voxnote"


# --------------------------------------------------------------------------------------------
# Benchmark


@dataclass
class Clip:
    name: str
    wav: Path
    reference: str | None
    seconds: float


@dataclass
class Row:
    model: str
    tier: str
    device: str
    device_name: str
    threads: str
    vad: bool
    beam: int
    load_ms: int = 0
    audio_s: float = 0.0
    compute_s: float = 0.0
    edits: int = 0
    ref_words: int = 0
    peak_mb: float = 0.0
    long_rtf: float | None = None
    errors: list[str] = field(default_factory=list)

    @property
    def rtf(self) -> float:
        return self.compute_s / self.audio_s if self.audio_s else 0.0

    @property
    def wer(self) -> float | None:
        return self.edits / self.ref_words if self.ref_words else None


def clips(fixtures: Path, long: list[str]) -> tuple[list[Clip], list[Clip]]:
    def duration(wav: Path) -> float:
        with wave.open(str(wav)) as w:
            return w.getnframes() / w.getframerate()

    fx = []
    for wav in sorted(fixtures.glob("*.wav")):
        ref = wav.with_suffix(".txt")
        fx.append(Clip(wav.stem, wav, ref.read_text(encoding="utf-8") if ref.exists() else None,
                       duration(wav)))
    longs = [Clip(Path(p).stem, Path(p), None, duration(Path(p))) for p in long]
    return fx, longs


def transcribe(engine: Engine, clip: Clip, language: str, vad: Path | None, beam: int):
    fields = {"wav_path": str(clip.wav.resolve()), "language": language, "beam_size": beam,
              "vad": vad is not None}
    if vad is not None:
        fields["vad_model_path"] = str(vad)
    texts = []
    start = time.perf_counter()
    for e in engine.events(engine.send("transcribe", **fields)):
        if e["event"] == "segment":
            texts.append(e["text"])
        elif e["event"] == "error":
            raise RuntimeError(f"{e['code']}: {e['message']}")
        elif e["event"] == "done":
            wall = time.perf_counter() - start
            return " ".join(texts), wall
    raise RuntimeError("transcription ended without done")


def run(args) -> int:
    catalog = json.loads(CATALOG.read_text(encoding="utf-8"))["models"]
    models_dir = Path(args.data) / "models" if args.data else data_dir() / "models"
    asr = [m for m in catalog if m["kind"] == "asr"]
    if args.models:
        wanted = args.models.split(",")
        asr = [m for m in asr if m["id"] in wanted]
    installed = [(m, models_dir / "asr" / m["id"] / m["file"]) for m in asr]
    installed = [(m, p) for m, p in installed if p.is_file()]
    if not installed:
        sys.exit(f"No hay modelos instalados en {models_dir}/asr (descárgalos en Configuración)")
    vad_model = next((m for m in catalog if m["kind"] == "vad"), None)
    vad_path = models_dir / "vad" / vad_model["id"] / vad_model["file"] if vad_model else None
    if vad_path is not None and not vad_path.is_file():
        vad_path = None

    exe = find_engine(args.engine)
    fx, longs = clips(Path(args.fixtures), args.long or [])
    if not fx and not longs:
        sys.exit("No hay audios: corre tools/fixtures/fetch.py o usa --long")

    probe = Engine(exe)
    hello = probe.call("hello", **{})
    devices = {d["type"]: d["name"] for d in probe.call("probe")["devices"]}
    probe.close()
    wanted_devices = args.devices.split(",") if args.devices else list(devices)
    vad_options = {"on": [True], "off": [False], "both": [True, False]}[args.vad]
    if vad_path is None and True in vad_options:
        print("Aviso: el VAD no está instalado; solo se mide sin VAD", file=sys.stderr)
        vad_options = [False]

    rows: list[Row] = []
    combos = itertools.product(installed, wanted_devices, args.threads.split(","), vad_options,
                               [int(b) for b in args.beam.split(",")])
    for (model, path), device, threads, use_vad, beam in combos:
        row = Row(model["id"], model["tier"], device, devices.get(device, "—"), threads, use_vad,
                  beam)
        rows.append(row)
        label = f"{model['id']} · {device} · hilos {threads} · VAD {'sí' if use_vad else 'no'}" \
                f" · beam {beam}"
        print(f"\n== {label}", flush=True)
        engine = Engine(exe)
        try:
            engine.call("hello")
            options = {} if threads == "auto" else {"threads": int(threads)}
            loaded = engine.call("load_model", model_path=str(path), device=device,
                                 options=options)
            if loaded["event"] == "error":
                row.errors.append(f"{loaded['code']}: {loaded['message']}")
                print("   ", row.errors[-1])
                continue
            row.load_ms = loaded.get("ms", 0)
            row.device_name = loaded.get("device_name", row.device_name)
            for clip in fx:
                text, wall = transcribe(engine, clip, args.language,
                                        vad_path if use_vad else None, beam)
                row.audio_s += clip.seconds
                row.compute_s += wall
                if clip.reference is not None:
                    edits, n = wer(clip.reference, text)
                    row.edits += edits
                    row.ref_words += n
                    print(f"   {clip.name}: RTF {wall / clip.seconds:.3f} · WER "
                          f"{edits / n:.1%}", flush=True)
            for clip in longs:
                _, wall = transcribe(engine, clip, args.language,
                                     vad_path if use_vad else None, beam)
                row.long_rtf = wall / clip.seconds
                print(f"   {clip.name} ({clip.seconds / 60:.0f} min): RTF {row.long_rtf:.3f}",
                      flush=True)
        except Exception as e:  # noqa: BLE001 - report and keep going
            row.errors.append(str(e))
            print("   error:", e)
        finally:
            engine.close()
            row.peak_mb = engine.peak_mb

    report = render(rows, hello, devices, fx, longs, args)
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    stamp = dt.datetime.now().strftime("%Y%m%d-%H%M")
    (out / f"bench-{stamp}.md").write_text(report, encoding="utf-8")
    (out / f"bench-{stamp}.json").write_text(
        json.dumps([r.__dict__ | {"rtf": r.rtf, "wer": r.wer} for r in rows], indent=2,
                   ensure_ascii=False), encoding="utf-8")
    print("\n" + report)
    print(f"Informe en {out / f'bench-{stamp}.md'}")
    return 0


def render(rows, hello, devices, fx, longs, args) -> str:
    audio = sum(c.seconds for c in fx)
    lines = [
        "# Benchmark de voxnote-asr",
        "",
        f"- Fecha: {dt.datetime.now():%Y-%m-%d %H:%M}",
        f"- Equipo: {platform.system()} {platform.release()} · "
        + " · ".join(f"{k}: {v}" for k, v in devices.items()),
        f"- Motor: voxnote-asr {hello.get('version', '?')} · backends "
        + ", ".join(hello.get("backends", [])),
        f"- Fixtures: {len(fx)} audios, {audio:.0f} s en total"
        + (f"; audio largo: {', '.join(c.name for c in longs)}" if longs else ""),
        f"- Idioma: {args.language}",
        "",
        "RTF = tiempo de cómputo / duración del audio (menor es mejor; 0.17 = 1 h en 10 min). "
        "Carga = tiempo de `load_model`. Memoria = pico de RAM del proceso (solo Linux).",
        "",
        "| Modelo | Nivel | Dispositivo | Hilos | VAD | Beam | Carga | RTF fixtures | RTF largo |"
        " WER | Memoria |",
        "|---|---|---|---|---|---|---|---|---|---|---|",
    ]
    for r in rows:
        if r.errors:
            lines.append(f"| {r.model} | {r.tier} | {r.device} | {r.threads} | "
                         f"{'sí' if r.vad else 'no'} | {r.beam} | — | — | — | — | "
                         f"error: {r.errors[0]} |")
            continue
        wer_text = f"{r.wer:.1%}" if r.wer is not None else "—"
        long_text = f"{r.long_rtf:.3f}" if r.long_rtf is not None else "—"
        mem = f"{r.peak_mb:.0f} MB" if r.peak_mb else "—"
        lines.append(
            f"| {r.model} | {r.tier} | {r.device} | {r.threads} | {'sí' if r.vad else 'no'} | "
            f"{r.beam} | {r.load_ms} ms | {r.rtf:.3f} | {long_text} | {wer_text} | {mem} |")
    lines += ["", "## Metas (ROADMAP §11.3, equipo de referencia)", ""]
    for r in rows:
        if r.errors or r.device != "VULKAN" or r.tier not in GOAL_RTF:
            continue
        rtf = r.long_rtf if r.long_rtf is not None else r.rtf
        ok = "✓" if rtf <= GOAL_RTF[r.tier] else "✗"
        lines.append(f"- {r.model} en gráfica: RTF {rtf:.3f} (meta ≤ {GOAL_RTF[r.tier]:.2f}) {ok}")
    for r in rows:
        if r.tier == "balanced" and r.wer is not None and not r.errors:
            ok = "✓" if r.wer <= GOAL_WER_BALANCED else "✗"
            lines.append(f"- WER Balanceada ({r.device}, hilos {r.threads}, VAD "
                         f"{'sí' if r.vad else 'no'}): {r.wer:.1%} (meta ≤ 15 %) {ok}")
    lines.append("")
    return "\n".join(lines)


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--engine", help="ruta de voxnote-asr (por defecto, engines/build/<preset>)")
    p.add_argument("--data", help="carpeta de datos de VoxNote (por defecto, la del sistema)")
    p.add_argument("--models", help="ids del catálogo separados por comas (por defecto, todos los"
                   " instalados)")
    p.add_argument("--devices", help="CPU,VULKAN (por defecto, los que reporta probe)")
    p.add_argument("--threads", default="auto", help="valores separados por comas: auto,2,4")
    p.add_argument("--vad", choices=["on", "off", "both"], default="on")
    p.add_argument("--beam", default="5", help="tamaños de beam separados por comas: 1,5")
    p.add_argument("--language", default="es")
    p.add_argument("--fixtures", default=str(FIXTURES))
    p.add_argument("--long", action="append", help="WAV largo de 16 kHz mono para medir RTF")
    p.add_argument("--out", default=str(ROOT / "build/bench"))
    p.add_argument("--self-test", action="store_true")
    args = p.parse_args()
    return self_test() if args.self_test else run(args)


if __name__ == "__main__":
    sys.exit(main())
