# Bundled third-party programs

The Redstone Film mod is licensed under the GNU LGPL 3.0 (see `LICENSE`).
**That license does not cover the programs in this folder.** They are separate works, shipped only so that Windows
players without them installed can still play media. The mod never links against them: it runs them as external
processes, and uses an already installed copy from `PATH` when there is one.

| File | Program | Version | License | Source |
|------|---------|---------|---------|--------|
| `ffmpeg.exe` | FFmpeg, "essentials" build by gyan.dev | 9.1 | GPL 3.0 (this build enables GPL components); see `FFMPEG_LICENSE.txt` | https://ffmpeg.org/download.html, https://www.gyan.dev/ffmpeg/builds/ |
| `yt-dlp.exe` | yt-dlp, standalone Windows build | 2026.12.06 | The Unlicense (public domain); the bundled Python runtime and libraries keep their own licenses | https://github.com/yt-dlp/yt-dlp |

The SHA-256 of each file is listed in `checksums.txt`. The mod verifies it before using an extracted copy.

To get the corresponding source code, use the source links above for the exact version listed.
