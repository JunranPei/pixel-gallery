"""Verify MPEG playback and returning from a video with no usable picture."""

import argparse
import re
import time

from check_android import Device, changed_pixels


PACKAGE = "com.pixel.gallery.multitask"
FOLDER = "/sdcard/Movies/PixelGalleryMpgQA/"


def open_video(device, filename, uri=None):
    device.run("logcat", "-c")
    uri = uri or "file://" + FOLDER + filename
    device.shell("am", "start", "-a", "android.intent.action.VIEW", "-d", uri,
                 "-t", "video/mpeg" if filename.endswith((".mpg", ".vob")) else "video/mp4",
                 "-n", f"{PACKAGE}/com.pixel.gallery.MainActivity")


def wait_for_motion(device, timeout=12):
    previous = device.frame()
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        time.sleep(.38)
        current = device.frame()
        if changed_pixels(previous, current) > 90:
            time.sleep(.38)
            if changed_pixels(current, device.frame()) > 90:
                return True
        previous = current
    return False


def back_to_grid(device):
    start = time.monotonic()
    device.shell("input", "keyevent", "BACK")
    elapsed = time.monotonic() - start
    assert elapsed < 2, f"Back took {elapsed:.2f}s"
    device.shell("uiautomator", "dump", "/sdcard/PixelGalleryMpgQA-window.xml")
    hierarchy = device.shell("cat", "/sdcard/PixelGalleryMpgQA-window.xml")
    assert "Pixel Gallery" in hierarchy, "Gallery grid did not return"
    return elapsed


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial")
    args = parser.parse_args()
    device = Device(args.serial)
    rows = device.shell("content", "query", "--uri", "content://media/external/video/media",
                        "--projection", "_id:_display_name:relative_path")
    indexed = {name: media_id for media_id, name in re.findall(
        r"_id=(\d+), _display_name=([^,]+), relative_path=Movies/PixelGalleryMpgQA/", rows)}
    for name in ("mpeg1.mpg", "mpeg2.mpg", "mpeg2-anamorphic.mpg", "mpeg2-interlaced.vob", "avc-aac.mp4"):
        uri = f"content://media/external/video/media/{indexed[name]}" if name in indexed else None
        open_video(device, name, uri)
        assert wait_for_motion(device), f"{name} showed no moving picture"
        elapsed = back_to_grid(device)
        print(f"{name}: moving picture, Back {elapsed:.2f}s", flush=True)
    for wait in (3, 12):
        open_video(device, "audio-without-video.mp4")
        time.sleep(wait)
        if wait == 12:
            device.shell("uiautomator", "dump", "/sdcard/PixelGalleryMpgQA-window.xml")
            hierarchy = device.shell("cat", "/sdcard/PixelGalleryMpgQA-window.xml")
            assert "Unable to play this video" in hierarchy, "Playback failure message not visible"
        elapsed = back_to_grid(device)
        print(f"No-video input after {wait}s: Back {elapsed:.2f}s", flush=True)
    device.shell("rm", "-f", "/sdcard/PixelGalleryMpgQA-window.xml")


if __name__ == "__main__":
    main()
