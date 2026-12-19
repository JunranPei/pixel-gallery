"""Open each sample in the trace build and verify moving pixels in Android screenshots."""

import argparse
import io
import json
from pathlib import Path
import re
import shlex
import subprocess
import time

from PIL import Image, ImageChops, ImageStat


PACKAGE = "com.pixel.gallery.viewertrace"
DEVICE_FOLDER = "/sdcard/Movies/PixelGalleryFormatQA"


class Device:
    def __init__(self, serial):
        self.adb = ["adb", "-s", serial]

    def run(self, *args, binary=False):
        data = subprocess.check_output([*self.adb, *args])
        return data if binary else data.decode("utf-8", errors="replace")

    def shell(self, *args):
        return self.run("shell", shlex.join(args))

    def events(self):
        return self.run("logcat", "-d", "-v", "brief", "ViewerLoadMetrics:I", "VLC:E", "AndroidRuntime:E", "*:S")

    def frame(self):
        image = Image.open(io.BytesIO(self.run("exec-out", "screencap", "-p", binary=True))).convert("RGB")
        width, height = image.size
        # Sample inside the video, away from the play button and bottom controls.
        area = (width * 31 // 100, height * 44 // 100, width * 68 // 100, height * 57 // 100)
        return image.crop(area).resize((180, 140))


def changed_pixels(first, second):
    return sum(value > 12 for value in ImageChops.difference(first, second).convert("L").getdata())


def play(device, sample, evidence, uri):
    name = sample["file"]
    device.run("logcat", "-c")
    device.shell("am", "start", "-a", "android.intent.action.VIEW", "-d", uri,
                 "-t", sample["mime"], "-n", f"{PACKAGE}/com.pixel.gallery.MainActivity")
    deadline = time.monotonic() + 15
    while time.monotonic() < deadline:
        log = device.events()
        if "name=VIDEO_BUFFER_AVAILABLE" in log or "name=VIDEO_PLAYBACK_FAILED" in log:
            break
        time.sleep(.22)
    # Allow time for a replacement surface after an audio-only decoder change.
    time.sleep(1.65 if name == "avc-black-intro.mp4" else .75)
    first = device.frame()
    time.sleep(.42)
    second = device.frame()
    time.sleep(.42)
    third = device.frame()
    log = device.events()
    lines = [line for line in log.splitlines() if " EVENT " in line or re.match(r"^[EW]/", line)]
    (evidence / (name + ".log")).write_text("\n".join(lines), encoding="utf-8")
    first.save(evidence / (name + ".png"))
    movement = [changed_pixels(first, second), changed_pixels(second, third)]
    content = [round(ImageStat.Stat(frame.convert("L")).mean[0], 1) for frame in (first, second, third)]
    software = "name=VIDEO_COMPATIBILITY_DECODER" in log
    audio_expected = any(s["codec_type"] == "audio" for s in sample["streams"])
    audio_selected = (
        bool(re.search(r"compatibilityAudioTracks=(?:[2-9]|[1-9]\d+)\b", log)) if software
        else "audioSelected=true" in log or "AUDIO_DECODER_INIT" in log
    )
    passed = (
        "name=VIDEO_BUFFER_AVAILABLE" in log and "showSurface=true" in log
        and min(movement) > 65 and min(content) > 5 and "FATAL EXCEPTION" not in log
        and (name != "avc-black-intro.mp4" or not software)
    )
    device.shell("input", "keyevent", "BACK")
    time.sleep(.23)
    return {"file": name, "video_passed": passed, "decoder": "LibVLC" if software else "Media3",
            "audio_expected": audio_expected, "audio_track_seen": audio_selected,
            "moving_pixels": movement, "mean_luma": content, "uri": uri}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial")
    parser.add_argument("samples", type=Path)
    parser.add_argument("evidence", type=Path)
    parser.add_argument("--stage", action="store_true")
    parser.add_argument("--media-store", action="store_true")
    parser.add_argument("--files", nargs="+")
    args = parser.parse_args()
    args.evidence.mkdir(parents=True, exist_ok=True)
    manifest = json.loads((args.samples / "manifest.json").read_text(encoding="utf-8"))
    device = Device(args.serial)
    device.shell("mkdir", "-p", DEVICE_FOLDER)
    if args.stage:
        for row in manifest:
            name = row["file"]
            if args.files and name not in args.files:
                continue
            device.run("push", str(args.samples / name), DEVICE_FOLDER + "/" + name)
            device.shell("content", "call", "--uri", "content://media", "--method", "scan_file",
                         "--arg", DEVICE_FOLDER.replace("/sdcard", "/storage/emulated/0") + "/" + name)
    rows = device.shell("content", "query", "--uri", "content://media/external/video/media",
                        "--projection", "_id:_display_name:relative_path")
    indexed = dict((name, media_id) for media_id, name in re.findall(
        r"_id=(\d+), _display_name=([^,]+), relative_path=Movies/PixelGalleryFormatQA/", rows))
    (args.evidence / "indexed.json").write_text(json.dumps(indexed, indent=2), encoding="utf-8")
    device.shell("am", "start", "-n", f"{PACKAGE}/com.pixel.gallery.MainActivity")
    time.sleep(1)
    reports = []
    for sample in manifest:
        name = sample["file"]
        if args.files and name not in args.files:
            continue
        uri = (
            f"content://media/external/video/media/{indexed[name]}"
            if args.media_store and name in indexed else "file://" + DEVICE_FOLDER + "/" + name
        )
        report = play(device, sample, args.evidence, uri)
        reports.append(report)
        print(json.dumps(report), flush=True)
        (args.evidence / "results.json").write_text(json.dumps(reports, indent=2) + "\n", encoding="utf-8")
    return 0 if reports and all(row["video_passed"] and row["audio_expected"] == row["audio_track_seen"]
                                for row in reports) else 1


if __name__ == "__main__":
    raise SystemExit(main())
