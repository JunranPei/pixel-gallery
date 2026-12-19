# Local video compatibility

The samples use a moving test pattern and, where specified, an 880 Hz tone. No user media is included.

| Container or stream | Tested file extensions | Video encodings in the corpus |
| --- | --- | --- |
| MPEG program stream and DVD VOB | MPG, VOB | MPEG-1, MPEG-2, interlaced MPEG-2, anamorphic MPEG-2 |
| MPEG transport stream | TS, MTS, M2TS | MPEG-2, H.264 |
| MPEG elementary video | M1V, M2V | MPEG-1, MPEG-2 |
| AVI | AVI | Microsoft MPEG-4 v3, Xvid, Motion JPEG |
| ASF | ASF, WMV | WMV1, WMV2 |
| Flash Video | FLV | Sorenson Spark, H.264 |
| RealMedia | RM | RealVideo 1 and 2 |
| Ogg | OGG, OGV | Theora |
| DV | DV | PAL DV |
| MXF | MXF | MPEG-2, DNxHD |
| NUT | NUT | FFV1 |
| IVF | IVF | VP8 |
| 3GPP and 3GPP2 | 3GP, 3G2 | H.263, MPEG-4 Part 2 |
| QuickTime | MOV | ProRes 4:2:2 10-bit, Cinepak, H.264 |
| Matroska | MKV | FFV1, H.264, HEVC Main 10 |
| WebM | WEBM | VP8, VP9, AV1 |
| MP4 | MP4 | H.264, HEVC, AV1 |

The corpus also exercises AAC, MP2, MP3, AC-3, PCM, AMR-NB, WMA, Vorbis, Opus and FLAC. Additional MP4 cases cover 10-bit and 4:2:2 H.264, HEVC with PQ signalling, 1080p at 60 fps, 2160p at 30 fps, variable frame rate, display rotation metadata, portrait video, fragmented MP4, video without audio, and a deliberately black opening. Matroska includes a file with two audio tracks.

Generate with a full FFmpeg 7.1.1 build and its matching ffprobe. The generator decodes each output and records the tracks read from the finished file.

    python tools/video-compatibility/generate.py artifacts/video-compatibility/samples

On an isolated Android test device, install the trace build, grant access to the test files, enable video autoplay and dismiss first-run dialogs. The test requires Python with Pillow. It opens samples through the production viewer, checks visible frame changes on the Android screen, and records the selected audio track and playback engine. The command below uses the media database URI where Android indexed the file. Other files are opened by path. HDR display quality and listening tests require separate verification.

    python tools/video-compatibility/check_android.py emulator-5560 artifacts/video-compatibility/samples artifacts/video-compatibility/verified --stage --media-store
