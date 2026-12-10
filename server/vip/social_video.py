"""Normalize approved-format profile video outside SQLite write transactions."""

import base64
import json
import math
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import BoundedSemaphore

MAX_BYTES = 3 * 1024 * 1024
MAX_BODY = ((MAX_BYTES + 2) // 3) * 4 + 512
ENCODER = BoundedSemaphore(1)


def probe(path):
    result = subprocess.run([
        "ffprobe", "-v", "error", "-protocol_whitelist", "file", "-f", "mov",
        "-enable_drefs", "0", "-show_entries",
        "format=duration:stream=codec_type,codec_name,width,height",
        "-of", "json", str(path),
    ], check=True, capture_output=True, timeout=5)
    data = json.loads(result.stdout)
    duration = float(data.get("format", {}).get("duration", 0))
    streams = data.get("streams", [])
    tracks = [track for track in streams if track.get("codec_type") == "video"]
    if (not math.isfinite(duration) or not 0 < duration <= 12 or len(tracks) != 1
            or tracks[0].get("codec_name") != "h264"
            or not all(2 <= tracks[0].get(axis, 0) <= 1920 for axis in ("width", "height"))):
        raise ValueError("invalid video")
    return streams


def normalize(payload):
    if not isinstance(payload, str) or len(payload) > MAX_BODY - 512:
        raise ValueError("invalid video size")
    raw = base64.b64decode(payload, validate=True)
    if not 8 <= len(raw) <= MAX_BYTES or raw[4:8] != b"ftyp":
        raise ValueError("invalid mp4")
    with TemporaryDirectory(prefix="remesh-video-") as directory:
        input_file = Path(directory) / "input.mp4"
        output_file = Path(directory) / "video.mp4"
        poster_file = Path(directory) / "poster.jpg"
        input_file.write_bytes(raw)
        probe(input_file)
        command = ["ffmpeg", "-v", "error", "-nostdin", "-protocol_whitelist", "file",
                   "-f", "mov", "-enable_drefs", "0", "-threads", "1"]
        subprocess.run(command + [
            "-i", str(input_file), "-map", "0:v:0", "-an", "-sn", "-dn",
            "-map_metadata", "-1", "-map_chapters", "-1",
            "-filter_threads", "1", "-vf", "scale=960:960:force_original_aspect_ratio=decrease:force_divisible_by=2,fps=30",
            "-c:v", "libx264", "-threads", "1", "-preset", "veryfast", "-crf", "22",
            "-maxrate", "1700k", "-bufsize", "1700k", "-pix_fmt", "yuv420p",
            "-movflags", "+faststart", "-fs", str(MAX_BYTES), str(output_file),
        ], check=True, capture_output=True, timeout=18)
        if output_file.stat().st_size >= MAX_BYTES or len(probe(output_file)) != 1:
            raise ValueError("invalid normalized video")
        subprocess.run(command + [
            "-i", str(output_file), "-frames:v", "1", "-threads", "1", "-q:v", "4", str(poster_file),
        ], check=True, capture_output=True, timeout=5)
        if poster_file.stat().st_size > 384 * 1024:
            raise ValueError("invalid poster")
        return output_file.read_bytes(), poster_file.read_bytes()
