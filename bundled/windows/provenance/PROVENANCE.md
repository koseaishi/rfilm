# Provenance of the bundled Windows binaries

Both programs are unmodified copies of official upstream releases downloaded from GitHub. Each SHA-256 below was
checked against the upstream release, and matches `checksums.txt`.

## yt-dlp.exe

- Project: yt-dlp, https://github.com/yt-dlp/yt-dlp
- Release: `2026.12.06`, published 2026-12-06, https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.06
- Download: https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.06/yt-dlp.exe (the file as released, not
  extracted from an archive)
- Size: 23634477 bytes
- SHA-256: `ac8abef21e2c2a6a341cff7969b05497aad40390b22beb5ab1bd1cdcf8792df5`

### Signatures

The `yt-dlp/` folder holds the release's own `SHA2-256SUMS` and `SHA2-512SUMS` files, their detached GPG signatures
(`.sig`), and the yt-dlp release signing key `public.key` (from the repository at the release tag:
https://github.com/yt-dlp/yt-dlp/blob/2026.12.06/public.key). All of them are byte-identical to the upstream copies.

- Signing key: Simon Sawicki (yt-dlp signing key), fingerprint `AC0C BBE6 848D 6A87 3464  AF4E 57CF 6593 3B5A 7581`

To verify:

```sh
gpg --import yt-dlp/public.key
gpg --verify yt-dlp/SHA2-256SUMS.sig yt-dlp/SHA2-256SUMS
gpg --verify yt-dlp/SHA2-512SUMS.sig yt-dlp/SHA2-512SUMS
grep ' yt-dlp.exe$' yt-dlp/SHA2-256SUMS   # must match the SHA-256 of the bundled yt-dlp.exe
```

## ffmpeg.exe

- Project: FFmpeg, https://ffmpeg.org (source: https://github.com/FFmpeg/FFmpeg/commit/74e4393595)
- Build: Gyan Doshi's "essentials" build, release `9.1`, published 2026-11-20. ffmpeg.org links to it from
  https://ffmpeg.org/download.html#build-windows ("Windows builds from gyan.dev"). Its GitHub repository
  (https://github.com/GyanD/codexffmpeg, linked from https://www.gyan.dev/ffmpeg/builds/) publishes the same release
  archives: https://github.com/GyanD/codexffmpeg/releases/tag/9.1
- Download: https://github.com/GyanD/codexffmpeg/releases/download/9.1/ffmpeg-9.1-essentials_build.zip (also at
  https://www.gyan.dev/ffmpeg/builds/packages/ffmpeg-9.1-essentials_build.zip)
  - Archive size: 119467219 bytes
  - Archive SHA-256: `b9bbbb3acece000cbeec994f856649354e52c773807841e78908374b24d658fd`
- Bundled file: `ffmpeg-9.1-essentials_build/bin/ffmpeg.exe` from that archive, unmodified
  - Size: 110590976 bytes
  - SHA-256: `ed8f66cb877087a96f5bbb40a2944f0e764f2ad8870d5cb647360d912e62bc07`
- `FFMPEG_LICENSE.txt` is `ffmpeg-9.1-essentials_build/LICENSE` from the same archive.

### Signatures

gyan.dev does not sign its builds. It publishes only a SHA-256 checksum per archive.
`ffmpeg/ffmpeg-9.1-essentials_build.zip.sha256` is that file, from
https://www.gyan.dev/ffmpeg/builds/packages/ffmpeg-9.1-essentials_build.zip.sha256. The same digest is shown for the
asset on the GitHub release.

To verify:

```sh
curl -LO https://github.com/GyanD/codexffmpeg/releases/download/9.1/ffmpeg-9.1-essentials_build.zip
sha256sum ffmpeg-9.1-essentials_build.zip   # must match ffmpeg/ffmpeg-9.1-essentials_build.zip.sha256
unzip -p ffmpeg-9.1-essentials_build.zip ffmpeg-9.1-essentials_build/bin/ffmpeg.exe | sha256sum
```
