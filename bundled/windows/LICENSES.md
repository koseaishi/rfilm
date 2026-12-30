# Bundled third-party programs

The Redstone Film mod is licensed under the GNU LGPL 3.0 (see `LICENSE`).
**That license does not cover the programs in this folder.** They are separate works, shipped only so that Windows
players without them installed can still play media. The mod never links against them: it runs them as external
processes, and uses an already installed copy from `PATH` when there is one.

| File | Program | Version | License | Source |
|------|---------|---------|---------|--------|
| `ffmpeg.exe` | FFmpeg, "essentials" build by gyan.dev | 9.1 | GPL 3.0 (this build enables GPL components); see `FFMPEG_LICENSE.txt` | https://github.com/GyanD/codexffmpeg/releases/tag/9.1 (source: https://github.com/FFmpeg/FFmpeg/commit/74e4393595) |
| `yt-dlp.exe` | yt-dlp, standalone Windows build | 2026.12.06 | The Unlicense (public domain); the bundled Python runtime and libraries keep their own licenses | https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.06 |

The SHA-256 of each file is listed in `checksums.txt`. The mod verifies it before using an extracted copy.
`provenance/PROVENANCE.md` (in `rfilm/bin/windows/` inside the mod jar) traces each file to its upstream release, and
`provenance/` also holds the upstream checksum files and signatures.

To get the corresponding source code, use the source links above for the exact version listed.
