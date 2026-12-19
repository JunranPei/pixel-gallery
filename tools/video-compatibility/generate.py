"""Generate the local-video compatibility corpus and record its actual streams."""

import argparse
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import subprocess


# filename, muxer, video encoder, audio encoder, MIME, extra output options
CASES = [
    ("mpeg1.mpg", "mpeg", "mpeg1video", "mp2", "video/mpeg", ""),
    ("mpeg2.mpg", "vob", "mpeg2video", "mp2", "video/mpeg", ""),
    ("mpeg2-interlaced.vob", "dvd", "mpeg2video", "ac3", "video/mpeg", "-flags +ilme+ildct -top 1"),
    ("mpeg2-ac3.ts", "mpegts", "mpeg2video", "ac3", "video/mp2t", ""),
    ("h264-ac3.m2ts", "mpegts", "libx264", "ac3", "video/mp2t", "-mpegts_m2ts_mode 1"),
    ("h264-aac.mts", "mpegts", "libx264", "aac", "video/mp2t", ""),
    ("h264-mp2.ts", "mpegts", "libx264", "mp2", "video/mp2t", ""),
    ("mpeg2-elementary.m2v", "mpeg2video", "mpeg2video", None, "video/mpeg", ""),
    ("mpeg1-elementary.m1v", "mpeg1video", "mpeg1video", None, "video/mpeg", ""),
    ("divx3.avi", "avi", "msmpeg4", "libmp3lame", "video/x-msvideo", ""),
    ("xvid.avi", "avi", "mpeg4", "libmp3lame", "video/x-msvideo", "-vtag XVID"),
    ("mjpeg-pcm.avi", "avi", "mjpeg", "pcm_s16le", "video/x-msvideo", "-pix_fmt yuvj420p"),
    ("wmv1.wmv", "asf", "wmv1", "wmav2", "video/x-ms-wmv", ""),
    ("wmv2.asf", "asf", "wmv2", "wmav2", "video/x-ms-asf", ""),
    ("sorenson.flv", "flv", "flv", "libmp3lame", "video/x-flv", ""),
    ("avc.flv", "flv", "libx264", "aac", "video/x-flv", ""),
    ("realvideo1.rm", "rm", "rv10", "ac3", "video/vnd.rn-realvideo", ""),
    ("realvideo2.rm", "rm", "rv20", "ac3", "video/vnd.rn-realvideo", ""),
    ("theora-vorbis.ogv", "ogg", "libtheora", "libvorbis", "video/ogg", ""),
    ("theora-opus.ogg", "ogg", "libtheora", "libopus", "video/ogg", ""),
    ("pal.dv", "dv", "dvvideo", "pcm_s16le", "video/dv", "-s 720x576"),
    ("mpeg2-pcm.mxf", "mxf", "mpeg2video", "pcm_s16le", "video/mxf", ""),
    ("dnxhd-pcm.mxf", "mxf", "dnxhd", "pcm_s16le", "video/mxf",
     "-s 1920x1080 -r 25 -pix_fmt yuv422p -b:v 36M"),
    ("ffv1-pcm.nut", "nut", "ffv1", "pcm_s16le", "video/x-nut", ""),
    ("vp8.ivf", "ivf", "libvpx", None, "video/x-ivf", ""),
    ("h263-amr.3gp", "3gp", "h263", "libopencore_amrnb", "video/3gpp", "-s 352x288 -ar 8000"),
    ("mpeg4-aac.3g2", "3g2", "mpeg4", "aac", "video/3gpp2", ""),
    ("prores-pcm.mov", "mov", "prores_ks", "pcm_s16le", "video/quicktime", "-pix_fmt yuv422p10le"),
    ("cinepak-pcm.mov", "mov", "cinepak", "pcm_s16le", "video/quicktime", ""),
    ("h264-pcm.mov", "mov", "libx264", "pcm_s16le", "video/quicktime", ""),
    ("ffv1-flac.mkv", "matroska", "ffv1", "flac", "video/x-matroska", ""),
    ("h264-ac3.mkv", "matroska", "libx264", "ac3", "video/x-matroska", ""),
    ("hevc-opus.mkv", "matroska", "libx265", "libopus", "video/x-matroska", "-pix_fmt yuv420p10le"),
    ("vp8-vorbis.webm", "webm", "libvpx", "libvorbis", "video/webm", ""),
    ("vp9-opus.webm", "webm", "libvpx-vp9", "libopus", "video/webm", ""),
    ("av1-opus.webm", "webm", "libaom-av1", "libopus", "video/webm", "-cpu-used 8"),
    ("avc-aac.mp4", "mp4", "libx264", "aac", "video/mp4", "-movflags +faststart"),
    ("avc-fragmented.mp4", "mp4", "libx264", "aac", "video/mp4", "-movflags +frag_keyframe+empty_moov"),
    ("avc-high10.mp4", "mp4", "libx264", "aac", "video/mp4", "-pix_fmt yuv420p10le"),
    ("avc-422.mp4", "mp4", "libx264", "aac", "video/mp4", "-pix_fmt yuv422p"),
    ("avc-variable-rate.mp4", "mp4", "libx264", "aac", "video/mp4",
     "-vf select=if(lt(t\\,2)\\,1\\,not(mod(n\\,3))) -fps_mode vfr"),
    ("hevc-main.mp4", "mp4", "libx265", "aac", "video/mp4", "-tag:v hvc1"),
    ("hevc-main10-hdr.mp4", "mp4", "libx265", "aac", "video/mp4",
     "-tag:v hvc1 -pix_fmt yuv420p10le -color_primaries bt2020 -color_trc smpte2084 -colorspace bt2020nc"),
    ("av1-aac.mp4", "mp4", "libaom-av1", "aac", "video/mp4", "-cpu-used 8"),
    ("avc-video-only.mp4", "mp4", "libx264", None, "video/mp4", ""),
    ("avc-black-intro.mp4", "mp4", "libx264", "aac", "video/mp4",
     "-vf drawbox=x=0:y=0:w=iw:h=ih:c=black:t=fill:enable=lt(t\\,1.5)"),
    ("hevc-portrait.mp4", "mp4", "libx265", "aac", "video/mp4", "-s 288x512 -tag:v hvc1"),
    ("avc-two-audio-tracks.mkv", "matroska", "libx264", "aac", "video/x-matroska",
     "-metadata:s:a:0 language=eng -metadata:s:a:1 language=zho"),
    ("avc-1080p60.mp4", "mp4", "libx264", "aac", "video/mp4", "-preset fast"),
    ("hevc-2160p30.mp4", "mp4", "libx265", "aac", "video/mp4", "-preset ultrafast -tag:v hvc1"),
    ("avc-rotated-metadata.mp4", "mp4", "libx264", "aac", "video/mp4", ""),
    ("mpeg2-anamorphic.mpg", "vob", "mpeg2video", "ac3", "video/mpeg", "-aspect 16:9"),
]


def run(*args):
    result = subprocess.run(args, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if result.returncode:
        raise RuntimeError(result.stderr.strip())
    return result.stdout


def generate(case, output):
    name, muxer, video, audio, mime, options = case
    destination = str(output / name)
    dimensions, rate = {"avc-1080p60.mp4": ("1920x1080", 60),
                        "hevc-2160p30.mp4": ("3840x2160", 30)}.get(name, ("352x288", 25))
    args = ["-f", "lavfi", "-i", f"testsrc2=size={dimensions}:rate={rate}",
            "-f", "lavfi", "-i", "sine=frequency=880:sample_rate=48000"]
    two_audio = name == "avc-two-audio-tracks.mkv"
    if two_audio:
        args += ["-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000"]
    args += ["-map", "0:v:0", "-c:v", video, "-pix_fmt", "yuv420p", "-threads:v", "2", "-g", str(rate)]
    if audio:
        args += ["-map", "1:a:0", "-c:a", audio, "-ac", "2"]
    if two_audio:
        args += ["-map", "2:a:0"]
    if audio == "libopencore_amrnb":
        args += ["-ac", "1", "-b:a", "12.2k"]
    if video == "libx265":
        args += ["-x265-params", "pools=2:frame-threads=2:log-level=error"]
    run("ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y", *args,
        *options.split(), "-t", "5", "-f", muxer, destination)
    if name == "avc-rotated-metadata.mp4":
        rotated = str(output / "rotated-temporary.mp4")
        run("ffmpeg", "-nostdin", "-v", "error", "-y", "-display_rotation", "90", "-i", destination,
            "-map", "0", "-c", "copy", rotated)
        Path(rotated).replace(destination)
    run("ffmpeg", "-nostdin", "-v", "error", "-xerror", "-i", destination,
        "-map", "0:v:0", "-map", "0:a?", "-f", "null", "-")
    probe = json.loads(run("ffprobe", "-v", "error", "-show_streams", "-show_format", "-of", "json", destination))
    if len([s for s in probe["streams"] if s["codec_type"] == "audio"]) != (2 if two_audio else int(bool(audio))):
        raise RuntimeError("unexpected audio stream count")
    return {"file": name, "mime": mime, "container": probe["format"]["format_name"],
            "streams": probe["streams"], "bytes": (output / name).stat().st_size}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("--files", nargs="+")
    args = parser.parse_args()
    output = args.output
    output.mkdir(parents=True, exist_ok=True)
    manifest = output / "manifest.json"
    rows = {
        row["file"]: row for row in json.loads(manifest.read_text(encoding="utf-8"))
    } if args.files and manifest.exists() else {}
    failures = {}
    with ThreadPoolExecutor(max_workers=3) as executor:
        pending = [(case[0], executor.submit(generate, case, output))
                   for case in CASES if not args.files or case[0] in args.files]
        for name, future in pending:
            try:
                rows[name] = future.result()
                print(f"OK {name}", flush=True)
            except RuntimeError as error:
                rows.pop(name, None)
                failures[name] = str(error)
                print(f"FAIL {name}: {error}", flush=True)
    manifest.write_text(json.dumps(list(rows.values()), indent=2) + "\n", encoding="utf-8")
    return bool(failures)


if __name__ == "__main__":
    raise SystemExit(main())
