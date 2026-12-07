#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Resident GPU Subtitle Worker powered by WEIFENG2333/VideoCaptioner + Faster-Whisper + NLLB-200 CUDA.
- Strictly pins all caches, models, and outputs to C: LocalAppData (never touches media drives).
- 100% Local Offline RTX GPU Transcription (large-v3-turbo) + 200-Language Neural Translation (NLLB-200-1.3B).
- Zero temporary audio files on disk (streams 16kHz mono WAV via FFmpeg stdout pipe into memory).
- Preemptive On-Demand Priority + Seek-Following 75s Windowed Pipeline.
- Power saving: CPU amplitude gate skips silent windows; 75s idle VRAM unload; 180s process self-exit (GPU P8).
- Privacy-sealed: disables all text/content logging; exposes only numeric/status metadata + SRT files.
"""

import argparse
import ctypes
import gc
import glob
import io
import json
import logging
import math
import os
import re
import subprocess
import threading
import time
from collections import deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse


def _bootstrap_environment() -> Path:
    default_root = os.path.join(
        os.environ.get("LOCALAPPDATA", r"C:\Users\Administrator\AppData\Local"),
        "LanMediaBrowser",
        "videocaptioner",
    )
    vc_root = Path(os.environ.get("VC_ROOT", default_root)).resolve()
    models_dir = vc_root / "models"
    appdata_dir = vc_root / "appdata"
    tmp_dir = vc_root / "tmp"
    for d in (vc_root, models_dir, appdata_dir, tmp_dir):
        d.mkdir(parents=True, exist_ok=True)

    os.environ["HF_HOME"] = str(models_dir)
    os.environ["HUGGINGFACE_HUB_CACHE"] = str(models_dir)
    os.environ["HF_HUB_DISABLE_SYMLINKS_WARNING"] = "1"
    os.environ["MODELSCOPE_CACHE"] = str(models_dir)
    os.environ["TORCH_HOME"] = str(models_dir)
    os.environ["TEMP"] = str(tmp_dir)
    os.environ["TMP"] = str(tmp_dir)
    os.environ["LOCALAPPDATA"] = str(appdata_dir)
    os.environ["APPDATA"] = str(appdata_dir)

    if os.environ.get("ALL_PROXY", "").lower().startswith("socks"):
        os.environ.pop("ALL_PROXY", None)
        os.environ.pop("all_proxy", None)

    site_pkgs = vc_root / "venv" / "Lib" / "site-packages"
    for sub in (("nvidia", "cublas", "bin"), ("nvidia", "cudnn", "bin"), ("nvidia", "cuda_nvrtc", "bin")):
        dll_dir = site_pkgs.joinpath(*sub)
        if dll_dir.is_dir():
            os.environ["PATH"] = str(dll_dir) + os.pathsep + os.environ.get("PATH", "")
            if hasattr(os, "add_dll_directory"):
                try:
                    os.add_dll_directory(str(dll_dir))
                except Exception:
                    pass

    # Strict privacy: silence all third-party & internal loggers so subtitle/transcript text is never logged
    logging.disable(logging.CRITICAL)
    return vc_root


VC_ROOT = _bootstrap_environment()

import ctranslate2  # noqa: E402
import huggingface_hub  # noqa: E402
import numpy as np  # noqa: E402
from faster_whisper import WhisperModel  # noqa: E402
from tokenizers import Tokenizer  # noqa: E402
from videocaptioner.core.asr.asr_data import ASRData, ASRDataSeg  # noqa: E402
from videocaptioner.core.entities import SubtitleLayoutEnum  # noqa: E402
from videocaptioner.core.translate.factory import TranslatorFactory  # noqa: E402
from videocaptioner.core.translate.types import TargetLanguage, TranslatorType  # noqa: E402

WINDOW_MS = 75_000
IDLE_VRAM_UNLOAD_SEC = 75.0
IDLE_PROCESS_EXIT_SEC = 180.0
BATCH_THERMAL_PACE_SEC = 0.25
CREATE_NO_WINDOW = 0x08000000 if os.name == "nt" else 0

NLLB_REPO_ID = "JustFrederik/nllb-200-distilled-1.3B-ct2-int8"
NLLB_TARGET_LANG = "zho_Hans"

# Whisper ISO 639-1 -> NLLB-200 FLORES-200 language code map
WHISPER_TO_NLLB_LANG = {
    "en": "eng_Latn",
    "ja": "jpn_Jpan",
    "ko": "kor_Hang",
    "ru": "rus_Cyrl",
    "fr": "fra_Latn",
    "de": "deu_Latn",
    "es": "spa_Latn",
    "it": "ita_Latn",
    "pt": "por_Latn",
    "nl": "nld_Latn",
    "pl": "pol_Latn",
    "tr": "tur_Latn",
    "uk": "ukr_Cyrl",
    "vi": "vie_Latn",
    "th": "tha_Thai",
    "id": "ind_Latn",
    "ms": "zsm_Latn",
    "tl": "tgl_Latn",
    "ar": "arb_Arab",
    "hi": "hin_Deva",
    "cs": "ces_Latn",
    "sv": "swe_Latn",
    "da": "dan_Latn",
    "fi": "fin_Latn",
    "no": "nob_Latn",
    "nn": "nno_Latn",
    "hu": "hun_Latn",
    "ro": "ron_Latn",
    "bg": "bul_Cyrl",
    "el": "ell_Grek",
    "he": "heb_Hebr",
    "fa": "pes_Arab",
    "ur": "urd_Arab",
    "bn": "ben_Beng",
    "ta": "tam_Taml",
    "te": "tel_Telu",
    "yue": "yue_Hant",
}

_SENTENCE_SPLIT_RE = re.compile(r"(?<=[.!?。！？])\s+")
_KANA_RE = re.compile(r"[\u3040-\u30ff]")
_HANGUL_RE = re.compile(r"[\uac00-\ud7af]")
_CYRILLIC_RE = re.compile(r"[\u0400-\u04ff]")
_HAN_RE = re.compile(r"[\u4e00-\u9fff]")
_LATIN_RE = re.compile(r"[A-Za-z]")


def _resolve_nllb_source_lang(detected_lang: str, sample_text: str) -> str | None:
    """Returns NLLB FLORES-200 source code, or None if text is already Mandarin Chinese."""
    if _KANA_RE.search(sample_text):
        return "jpn_Jpan"
    if _HANGUL_RE.search(sample_text):
        return "kor_Hang"
    if detected_lang == "zh":
        # Verify it is not actually English/foreign speech mis-tagged on code-switched clips
        han_cnt = len(_HAN_RE.findall(sample_text))
        lat_cnt = len(_LATIN_RE.findall(sample_text))
        if han_cnt >= 2 or lat_cnt < 6:
            return None
        return "eng_Latn"
    if detected_lang in WHISPER_TO_NLLB_LANG:
        return WHISPER_TO_NLLB_LANG[detected_lang]
    if _CYRILLIC_RE.search(sample_text):
        return "rus_Cyrl"
    if _HAN_RE.search(sample_text) and not _LATIN_RE.search(sample_text):
        return None
    return "eng_Latn"


def _is_pid_alive(pid: int) -> bool:
    if pid <= 0:
        return True
    if os.name == "nt":
        PROCESS_QUERY_LIMITED_INFORMATION = 0x1000
        STILL_ACTIVE = 259
        handle = ctypes.windll.kernel32.OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, False, pid)
        if not handle:
            return False
        try:
            exit_code = ctypes.c_ulong()
            if ctypes.windll.kernel32.GetExitCodeProcess(handle, ctypes.byref(exit_code)):
                return exit_code.value == STILL_ACTIVE
            return False
        finally:
            ctypes.windll.kernel32.CloseHandle(handle)
    else:
        try:
            os.kill(pid, 0)
            return True
        except OSError:
            return False


def _atomic_write_utf8(target: Path, content: str) -> None:
    target.parent.mkdir(parents=True, exist_ok=True)
    tmp = target.with_name(f"{target.name}.{os.getpid()}.{threading.get_ident()}.tmp")
    with open(tmp, "w", encoding="utf-8") as f:
        f.write(content)
    os.replace(str(tmp), str(target))


class SubtitleJob:
    def __init__(self, sub_key: str, video_path: str, out_dir: str, duration_ms: int, focus_ms: int):
        self.sub_key = sub_key
        self.video_path = video_path
        self.out_dir = Path(out_dir)
        self.duration_ms = max(0, int(duration_ms))
        self.focus_ms = max(0, int(focus_ms))
        self.num_windows = max(1, math.ceil(self.duration_ms / WINDOW_MS)) if self.duration_ms > 0 else 1
        self.completed_windows: set[int] = set()
        self.segments_by_window: dict[int, list[tuple[int, int, str, str]]] = {}
        self.detected_lang = ""
        self.rev = 0
        self.cue_count = 0
        self.state = "queued"
        self.complete = False
        self.canceled = False
        self.error_code = ""
        self.updated_ms = int(time.time() * 1000)

    def recalc_windows(self, duration_ms: int) -> None:
        if duration_ms > 0:
            self.duration_ms = duration_ms
            self.num_windows = max(1, math.ceil(duration_ms / WINDOW_MS))

    def next_window_index(self, on_demand: bool) -> int | None:
        if self.canceled or self.complete:
            return None
        if len(self.completed_windows) >= self.num_windows:
            self.complete = True
            self.state = "ready"
            return None
        if on_demand:
            focus_win = min(max(0, self.focus_ms // WINDOW_MS), self.num_windows - 1)
            for offset in range(self.num_windows):
                idx = (focus_win + offset) % self.num_windows
                if idx not in self.completed_windows:
                    return idx
        else:
            for idx in range(self.num_windows):
                if idx not in self.completed_windows:
                    return idx
        return None

    def to_status_dict(self, is_on_demand: bool) -> dict:
        done_cnt = len(self.completed_windows)
        total_cnt = max(1, self.num_windows)
        progress = 1.0 if self.complete else round(done_cnt / total_cnt, 4)
        return {
            "ok": True,
            "subKey": self.sub_key,
            "state": "ready" if self.complete else self.state,
            "complete": self.complete,
            "rev": self.rev,
            "progress": progress,
            "completedWindows": done_cnt,
            "totalWindows": total_cnt,
            "cueCount": self.cue_count,
            "durationMs": self.duration_ms,
            "lang": self.detected_lang,
            "priority": "on_demand" if is_on_demand else "batch",
            "errorCode": self.error_code,
            "updatedMs": self.updated_ms,
        }


class VideoCaptionerEngine:
    def __init__(self, ffmpeg_path: str):
        self.ffmpeg_path = ffmpeg_path
        self.lock = threading.Lock()
        self.wakeup = threading.Condition(self.lock)
        self.jobs: dict[str, SubtitleJob] = {}
        self.active_on_demand_key: str | None = None
        self.batch_queue: deque[str] = deque()

        self._whisper: WhisperModel | None = None
        self._nllb_translator: ctranslate2.Translator | None = None
        self._nllb_tokenizer: Tokenizer | None = None
        self._device_used = "cuda"
        self._last_gpu_use = time.time()
        self._last_activity = time.time()
        self._running = True

        self._worker_thread = threading.Thread(target=self._worker_loop, name="VC-GPU-Worker", daemon=True)
        self._worker_thread.start()

    def _done_meta_path(self, out_dir: Path, sub_key: str) -> Path:
        return out_dir / f"{sub_key}.done.json"

    def _check_disk_done(self, out_dir: Path, sub_key: str) -> dict | None:
        done_file = self._done_meta_path(out_dir, sub_key)
        zh_srt = out_dir / f"{sub_key}.zh.srt"
        if done_file.is_file() and zh_srt.is_file():
            try:
                meta = json.loads(done_file.read_text(encoding="utf-8"))
                return {
                    "ok": True,
                    "subKey": sub_key,
                    "state": "ready",
                    "complete": True,
                    "rev": int(meta.get("rev", 1)),
                    "progress": 1.0,
                    "completedWindows": int(meta.get("totalWindows", 1)),
                    "totalWindows": int(meta.get("totalWindows", 1)),
                    "cueCount": int(meta.get("cueCount", 0)),
                    "durationMs": int(meta.get("durationMs", 0)),
                    "lang": str(meta.get("lang", "")),
                    "priority": "cached",
                    "errorCode": "",
                    "updatedMs": int(meta.get("updatedMs", 0)),
                }
            except Exception:
                return None
        return None

    def submit_request(
        self,
        sub_key: str,
        video_path: str,
        out_dir: str,
        duration_ms: int,
        focus_ms: int,
        priority: str,
        force: bool = False,
    ) -> dict:
        out_path = Path(out_dir)
        if not force:
            cached = self._check_disk_done(out_path, sub_key)
            if cached is not None:
                return cached

        with self.lock:
            self._last_activity = time.time()
            job = self.jobs.get(sub_key)
            if job is None or force or job.state == "error" or job.canceled:
                job = SubtitleJob(sub_key, video_path, out_dir, duration_ms, focus_ms)
                self.jobs[sub_key] = job
            else:
                if duration_ms > 0 and job.duration_ms <= 0:
                    job.recalc_windows(duration_ms)
                job.focus_ms = max(0, int(focus_ms))

            if priority == "on_demand":
                self.active_on_demand_key = sub_key
                job.focus_ms = max(0, int(focus_ms))
            else:
                if sub_key not in self.batch_queue and not job.complete:
                    self.batch_queue.append(sub_key)

            self.wakeup.notify_all()
            return job.to_status_dict(self.active_on_demand_key == sub_key)

    def update_focus(self, sub_key: str, focus_ms: int) -> dict:
        with self.lock:
            self._last_activity = time.time()
            job = self.jobs.get(sub_key)
            if job is None:
                return {"ok": False, "errorCode": "not_found"}
            job.focus_ms = max(0, int(focus_ms))
            self.active_on_demand_key = sub_key
            self.wakeup.notify_all()
            return job.to_status_dict(True)

    def get_status(self, sub_key: str, out_dir: str) -> dict:
        out_path = Path(out_dir)
        with self.lock:
            job = self.jobs.get(sub_key)
            if job is not None:
                return job.to_status_dict(self.active_on_demand_key == sub_key)
        cached = self._check_disk_done(out_path, sub_key)
        if cached is not None:
            return cached
        return {
            "ok": True,
            "subKey": sub_key,
            "state": "idle",
            "complete": False,
            "rev": 0,
            "progress": 0.0,
            "completedWindows": 0,
            "totalWindows": 0,
            "cueCount": 0,
            "durationMs": 0,
            "lang": "",
            "priority": "none",
            "errorCode": "",
            "updatedMs": 0,
        }

    def get_queue_summary(self) -> dict:
        with self.lock:
            batch_pending = 0
            batch_done = 0
            for k in list(self.batch_queue):
                j = self.jobs.get(k)
                if j and not j.canceled:
                    if j.complete:
                        batch_done += 1
                    else:
                        batch_pending += 1
            return {
                "ok": True,
                "gpuLoaded": self._whisper is not None or self._nllb_translator is not None,
                "device": self._device_used,
                "activeOnDemandKey": self.active_on_demand_key or "",
                "batchPending": batch_pending,
                "batchCompleted": batch_done,
            }

    def cancel_batch(self) -> dict:
        with self.lock:
            while self.batch_queue:
                k = self.batch_queue.popleft()
                if k != self.active_on_demand_key:
                    j = self.jobs.get(k)
                    if j and not j.complete:
                        j.canceled = True
                        j.state = "idle"
            self.wakeup.notify_all()
            return {"ok": True}

    def _ensure_whisper_model(self) -> WhisperModel:
        now = time.time()
        self._last_gpu_use = now
        self._last_activity = now
        if self._whisper is not None:
            return self._whisper
        model_dir = str(VC_ROOT / "models")
        for device, ctype in (("cuda", "float16"), ("cpu", "int8")):
            for local_only in (True, False):
                try:
                    self._whisper = WhisperModel(
                        "large-v3-turbo",
                        device=device,
                        compute_type=ctype,
                        cpu_threads=2,
                        num_workers=1,
                        download_root=model_dir,
                        local_files_only=local_only,
                    )
                    self._device_used = device
                    return self._whisper
                except Exception:
                    continue
        raise RuntimeError("whisper_init_failed")

    def _ensure_nllb_translator(self) -> tuple[ctranslate2.Translator, Tokenizer]:
        now = time.time()
        self._last_gpu_use = now
        self._last_activity = now
        if self._nllb_translator is not None and self._nllb_tokenizer is not None:
            return self._nllb_translator, self._nllb_tokenizer

        models_root = VC_ROOT / "models"
        snap_candidates = glob.glob(
            str(models_root / "models--JustFrederik--nllb-200-distilled-1.3B-ct2-int8" / "snapshots" / "*")
        )
        nllb_dir = None
        for cand in snap_candidates:
            if os.path.isfile(os.path.join(cand, "model.bin")) and os.path.isfile(os.path.join(cand, "tokenizer.json")):
                nllb_dir = cand
                break

        if nllb_dir is None:
            if not os.environ.get("HTTP_PROXY"):
                os.environ["HTTP_PROXY"] = "http://127.0.0.1:7897"
                os.environ["HTTPS_PROXY"] = "http://127.0.0.1:7897"
            nllb_dir = huggingface_hub.snapshot_download(NLLB_REPO_ID, cache_dir=str(models_root))

        tok = Tokenizer.from_file(os.path.join(nllb_dir, "tokenizer.json"))
        try:
            tr = ctranslate2.Translator(
                nllb_dir,
                device="cuda",
                compute_type="int8_float16",
                intra_threads=2,
                inter_threads=1,
            )
        except Exception:
            tr = ctranslate2.Translator(
                nllb_dir,
                device="cpu",
                compute_type="int8",
                intra_threads=2,
                inter_threads=1,
            )
        self._nllb_translator = tr
        self._nllb_tokenizer = tok
        return tr, tok

    @staticmethod
    def _has_audible_speech_energy(wav_bytes: bytes) -> bool:
        if len(wav_bytes) <= 512:
            return False
        try:
            pcm = np.frombuffer(wav_bytes[44:], dtype=np.int16)
            if pcm.size == 0:
                return False
            peak = int(np.max(np.abs(pcm[::4])))
            return peak >= 180
        except Exception:
            return True

    def _probe_duration_ms(self, video_path: str) -> int:
        if not self.ffmpeg_path or not os.path.isfile(self.ffmpeg_path):
            return 0
        try:
            proc = subprocess.run(
                [self.ffmpeg_path, "-hide_banner", "-i", video_path],
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                timeout=10,
                creationflags=CREATE_NO_WINDOW,
            )
            stderr_txt = proc.stderr.decode("utf-8", errors="ignore")
            m = re.search(r"Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)", stderr_txt)
            if m:
                h = int(m.group(1))
                mi = int(m.group(2))
                s = float(m.group(3))
                return int(round((h * 3600 + mi * 60 + s) * 1000))
        except Exception:
            pass
        return 0

    def _extract_wav_window_bytes(self, video_path: str, start_ms: int, length_ms: int | None) -> bytes:
        cmd = [self.ffmpeg_path, "-hide_banner", "-loglevel", "error"]
        if start_ms > 0:
            cmd += ["-ss", f"{start_ms / 1000.0:.3f}"]
        cmd += ["-i", video_path]
        if length_ms is not None and length_ms > 0:
            cmd += ["-t", f"{length_ms / 1000.0:.3f}"]
        cmd += [
            "-vn",
            "-ac",
            "1",
            "-ar",
            "16000",
            "-c:a",
            "pcm_s16le",
            "-f",
            "wav",
            "pipe:1",
        ]
        proc = subprocess.run(
            cmd,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            timeout=90,
            creationflags=CREATE_NO_WINDOW,
        )
        return proc.stdout if proc.returncode == 0 else b""

    def _translate_asr_to_zh(self, window_asr: ASRData, detected_lang: str) -> ASRData:
        if not window_asr.segments:
            return window_asr

        combined_sample = " ".join(s.text for s in window_asr.segments[:8])
        src_nllb = _resolve_nllb_source_lang(detected_lang, combined_sample)
        if src_nllb is None:
            for seg in window_asr.segments:
                seg.translated_text = seg.text
            return window_asr

        # 1. Optional Custom LLM Translator from VideoCaptioner if configured in vc_config.json
        cfg_file = VC_ROOT / "vc_config.json"
        if cfg_file.is_file():
            try:
                custom_cfg = json.loads(cfg_file.read_text(encoding="utf-8"))
                if custom_cfg.get("llm_api_key") and custom_cfg.get("llm_base_url") and custom_cfg.get("llm_model"):
                    os.environ["OPENAI_API_KEY"] = str(custom_cfg["llm_api_key"])
                    os.environ["OPENAI_BASE_URL"] = str(custom_cfg["llm_base_url"])
                    llm_tr = TranslatorFactory.create_translator(
                        translator_type=TranslatorType.OPENAI,
                        thread_num=3,
                        batch_num=12,
                        target_language=TargetLanguage.SIMPLIFIED_CHINESE,
                        model=str(custom_cfg["llm_model"]),
                    )
                    res = llm_tr.translate_subtitle(window_asr)
                    if all(s.translated_text.strip() for s in res.segments):
                        return res
            except Exception:
                pass

        # 2. Primary 100% Local Offline RTX GPU Neural Translation (CTranslate2 NLLB-200-1.3B)
        tr, tok = self._ensure_nllb_translator()
        flat_tokens: list[list[str]] = []
        seg_slice_spans: list[tuple[int, int]] = []

        strip_special = {"<s>", "</s>", "<unk>", "<pad>", src_nllb, NLLB_TARGET_LANG, "eng_Latn"}

        for seg in window_asr.segments:
            raw_txt = seg.text.strip()
            # Per-segment script check for multi-language videos (e.g. English + Japanese mixed)
            seg_src = _resolve_nllb_source_lang(detected_lang, raw_txt)
            if seg_src is None:
                seg_slice_spans.append((-1, -1))
                continue

            sub_sentences = [p.strip() for p in _SENTENCE_SPLIT_RE.split(raw_txt) if p and p.strip()]
            if not sub_sentences:
                sub_sentences = [raw_txt]

            start_idx = len(flat_tokens)
            for sub_s in sub_sentences:
                enc = tok.encode(sub_s)
                core_toks = [t for t in enc.tokens if t not in strip_special]
                if not core_toks:
                    continue
                # Official CTranslate2 NLLB-200 source sequence: [src_lang_code] + content_tokens + ['</s>']
                flat_tokens.append([seg_src] + core_toks + ["</s>"])
            end_idx = len(flat_tokens)
            seg_slice_spans.append((start_idx, end_idx))

        translated_clauses: list[str] = []
        if flat_tokens:
            results = tr.translate_batch(
                flat_tokens,
                target_prefix=[[NLLB_TARGET_LANG]] * len(flat_tokens),
                beam_size=3,
                max_batch_size=32,
                max_decoding_length=220,
            )
            for r in results:
                hyp = r.hypotheses[0] if r.hypotheses else []
                clean_toks = [t for t in hyp if t not in (NLLB_TARGET_LANG, "</s>", "<s>", "<unk>", "<pad>")]
                ids = [tok.token_to_id(t) for t in clean_toks]
                valid_ids = [i for i in ids if i is not None]
                zh_clause = tok.decode(valid_ids, skip_special_tokens=True).strip() if valid_ids else ""
                translated_clauses.append(zh_clause)

        for seg, (s_i, e_i) in zip(window_asr.segments, seg_slice_spans):
            if s_i < 0 or e_i <= s_i:
                seg.translated_text = seg.text.strip()
            else:
                joined_zh = " ".join(c for c in translated_clauses[s_i:e_i] if c).strip()
                seg.translated_text = joined_zh if joined_zh else seg.text.strip()

        return window_asr

    def _pick_next_task(self) -> tuple[SubtitleJob | None, int | None, bool]:
        if self.active_on_demand_key:
            od_job = self.jobs.get(self.active_on_demand_key)
            if od_job and not od_job.canceled and not od_job.complete and od_job.state != "error":
                win_idx = od_job.next_window_index(on_demand=True)
                if win_idx is not None:
                    return od_job, win_idx, True

        while self.batch_queue:
            b_key = self.batch_queue[0]
            b_job = self.jobs.get(b_key)
            if b_job is None or b_job.canceled or b_job.complete or b_job.state == "error":
                self.batch_queue.popleft()
                continue
            win_idx = b_job.next_window_index(on_demand=False)
            if win_idx is None:
                self.batch_queue.popleft()
                continue
            return b_job, win_idx, False

        return None, None, False

    def _worker_loop(self) -> None:
        while self._running:
            with self.lock:
                job, win_idx, is_od = self._pick_next_task()
                if job is None or win_idx is None:
                    idle_sec = time.time() - self._last_activity
                    if (self._whisper is not None or self._nllb_translator is not None) and (
                        time.time() - self._last_gpu_use
                    ) > IDLE_VRAM_UNLOAD_SEC:
                        self._whisper = None
                        self._nllb_translator = None
                        self._nllb_tokenizer = None
                        gc.collect()
                    if idle_sec > IDLE_PROCESS_EXIT_SEC:
                        os._exit(0)
                    self.wakeup.wait(timeout=5.0)
                    continue
                self._last_activity = time.time()
                job.state = "running"
                video_path = job.video_path
                out_dir = job.out_dir
                sub_key = job.sub_key
                known_dur = job.duration_ms

            try:
                if not os.path.isfile(video_path):
                    with self.lock:
                        job.state = "error"
                        job.error_code = "video_not_found"
                    continue

                if known_dur <= 0:
                    probed = self._probe_duration_ms(video_path)
                    with self.lock:
                        if probed > 0:
                            job.recalc_windows(probed)
                        win_idx = job.next_window_index(on_demand=is_od)
                        if win_idx is None:
                            continue
                        known_dur = job.duration_ms

                start_ms = win_idx * WINDOW_MS
                slice_len_ms = WINDOW_MS if known_dur > 0 else None

                wav_bytes = self._extract_wav_window_bytes(video_path, start_ms, slice_len_ms)
                window_tuples: list[tuple[int, int, str, str]] = []
                lang_code = ""

                if self._has_audible_speech_energy(wav_bytes):
                    model = self._ensure_whisper_model()
                    segments_iter, info = model.transcribe(
                        io.BytesIO(wav_bytes),
                        language=None,
                        beam_size=2,
                        best_of=2,
                        vad_filter=True,
                        vad_parameters=dict(min_silence_duration_ms=360, speech_pad_ms=220),
                        condition_on_previous_text=False,
                    )
                    lang_code = getattr(info, "language", "") or ""
                    raw_segs: list[ASRDataSeg] = []
                    for s in segments_iter:
                        txt = (s.text or "").strip()
                        if not txt:
                            continue
                        s_ms = start_ms + max(0, int(round(s.start * 1000.0)))
                        e_ms = start_ms + max(int(round(s.start * 1000.0)) + 120, int(round(s.end * 1000.0)))
                        raw_segs.append(ASRDataSeg(text=txt, start_time=s_ms, end_time=e_ms))

                    if raw_segs:
                        win_asr = ASRData(raw_segs)
                        win_asr = self._translate_asr_to_zh(win_asr, lang_code)
                        for seg in win_asr.segments:
                            zh = seg.translated_text.strip() if seg.translated_text else seg.text.strip()
                            window_tuples.append((seg.start_time, seg.end_time, seg.text.strip(), zh))

                with self.lock:
                    if job.canceled:
                        continue
                    if lang_code and not job.detected_lang:
                        job.detected_lang = lang_code
                    job.segments_by_window[win_idx] = window_tuples
                    job.completed_windows.add(win_idx)

                    merged_segs: list[ASRDataSeg] = []
                    for w_k in sorted(job.segments_by_window.keys()):
                        for st, et, orig_t, zh_t in job.segments_by_window[w_k]:
                            merged_segs.append(ASRDataSeg(text=orig_t, start_time=st, end_time=et, translated_text=zh_t))

                    is_done_now = len(job.completed_windows) >= job.num_windows
                    next_rev = job.rev + 1
                    total_wins = job.num_windows
                    cur_dur = job.duration_ms
                    cur_lang = job.detected_lang

                full_asr = ASRData(merged_segs)
                zh_srt_text = full_asr.to_srt(layout=SubtitleLayoutEnum.ONLY_TRANSLATE)
                bi_srt_text = full_asr.to_srt(layout=SubtitleLayoutEnum.TRANSLATE_ON_TOP)
                orig_srt_text = full_asr.to_srt(layout=SubtitleLayoutEnum.ONLY_ORIGINAL)

                _atomic_write_utf8(out_dir / f"{sub_key}.zh.srt", zh_srt_text)
                _atomic_write_utf8(out_dir / f"{sub_key}.bi.srt", bi_srt_text)
                _atomic_write_utf8(out_dir / f"{sub_key}.orig.srt", orig_srt_text)

                now_ms = int(time.time() * 1000)
                if is_done_now:
                    done_meta = {
                        "complete": True,
                        "rev": next_rev,
                        "totalWindows": total_wins,
                        "cueCount": len(full_asr.segments),
                        "durationMs": cur_dur,
                        "lang": cur_lang,
                        "updatedMs": now_ms,
                    }
                    _atomic_write_utf8(self._done_meta_path(out_dir, sub_key), json.dumps(done_meta))

                with self.lock:
                    job.rev = next_rev
                    job.cue_count = len(full_asr.segments)
                    job.updated_ms = now_ms
                    if is_done_now:
                        job.complete = True
                        job.state = "ready"
                        job.segments_by_window.clear()
                        if self.active_on_demand_key == sub_key:
                            self.active_on_demand_key = None

                if not is_od:
                    time.sleep(BATCH_THERMAL_PACE_SEC)

            except Exception:
                with self.lock:
                    job.state = "error"
                    job.error_code = "worker_exception"


ENGINE: VideoCaptionerEngine | None = None


class DaemonHandler(BaseHTTPRequestHandler):
    def log_message(self, format: str, *args) -> None:
        return

    def _send_json(self, code: int, obj: dict) -> None:
        raw = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self) -> None:
        parsed = urlparse(self.path)
        qs = parse_qs(parsed.query)
        if parsed.path == "/health":
            self._send_json(200, ENGINE.get_queue_summary() if ENGINE else {"ok": False})
            return
        if parsed.path == "/status":
            sub_key = qs.get("subKey", [""])[0]
            out_dir = qs.get("outDir", [""])[0]
            self._send_json(200, ENGINE.get_status(sub_key, out_dir))
            return
        self._send_json(404, {"ok": False})

    def do_POST(self) -> None:
        parsed = urlparse(self.path)
        length = int(self.headers.get("Content-Length", "0") or "0")
        body_bytes = self.rfile.read(length) if length > 0 else b"{}"
        try:
            body = json.loads(body_bytes.decode("utf-8"))
        except Exception:
            body = {}

        if parsed.path == "/submit":
            res = ENGINE.submit_request(
                sub_key=str(body.get("subKey", "")),
                video_path=str(body.get("videoPath", "")),
                out_dir=str(body.get("outDir", "")),
                duration_ms=int(body.get("durationMs", 0)),
                focus_ms=int(body.get("focusMs", 0)),
                priority=str(body.get("priority", "on_demand")),
                force=bool(body.get("force", False)),
            )
            self._send_json(200, res)
            return

        if parsed.path == "/focus":
            res = ENGINE.update_focus(
                sub_key=str(body.get("subKey", "")),
                focus_ms=int(body.get("focusMs", 0)),
            )
            self._send_json(200, res)
            return

        if parsed.path == "/cancel-batch":
            self._send_json(200, ENGINE.cancel_batch())
            return

        self._send_json(404, {"ok": False})


def main() -> None:
    global ENGINE
    parser = argparse.ArgumentParser()
    parser.add_argument("--port", type=int, default=41889)
    parser.add_argument("--ffmpeg", type=str, required=True)
    parser.add_argument("--parent-pid", type=int, default=0)
    args = parser.parse_args()

    ENGINE = VideoCaptionerEngine(ffmpeg_path=args.ffmpeg)

    if args.parent_pid > 0:
        def _watchdog():
            while True:
                time.sleep(5.0)
                if not _is_pid_alive(args.parent_pid):
                    os._exit(0)
        threading.Thread(target=_watchdog, name="ParentWatchdog", daemon=True).start()

    server = ThreadingHTTPServer(("127.0.0.1", args.port), DaemonHandler)
    server.serve_forever()


if __name__ == "__main__":
    main()
