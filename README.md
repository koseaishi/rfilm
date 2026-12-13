# Redstone Film (rfilm)

A Fabric mod for Minecraft 26.4 that adds TVs, billboard screens, a projector, a phone, a remote and speakers that play
online videos (YouTube and anything else yt-dlp supports) and local video files. Playback is synchronised for every
player on the server.

## Content

| Item | What it does |
|------|--------------|
| **RTV (3x2, 6x4)** | A TV that is mounted on a wall or stands on the ground, facing north, east, south or west. You can switch it between landscape and portrait in its settings. |
| **Screen Panel** | 1x1 panels you place on any face. Right click one with an empty hand to join the largest filled rectangle around it into a single screen (up to 32x32), framed by one seamless bezel. Panels outside that rectangle are left out. Add more panels and right click the screen with an empty hand to grow it; it keeps playing. |
| **Projector** | Projects the picture onto the blocks in front of it, up to 15 blocks away, as a see-through layer: the darker it is there, the more it stands out (from 10 % opaque in full light to 90 % in the dark). The picture is 0.6 blocks wide per block of distance. Its lens faces you when you place it. Right click the projector to open its settings. |
| **Rhone** | A phone. Right click to open a personal player that only you see and hear. |
| **RRemote** | Right click a screen to pair with it, then right click in the air to control that screen from up to 64 blocks away. |
| **Speakers (small, medium, large)** | Extend a screen's audio range to 32, 64 or 128 blocks. To link one, right click the speaker with a remote, then right click a screen. The speaker must be within 16 blocks of the screen. Up close, the large speaker plays louder than normal, and while you stand on the ground near it, loud sound shakes your view (scaled by the "Distortion Effects" accessibility setting; off at 0 %). |

### Using a screen

- **Right click** the picture to pause or resume it. This also shows the controls for a few seconds: the timeline,
  play/pause and a settings button.
  - While they are shown, right click the play button or the settings button to use it.
  - Hold right click on the timeline and look along it to scrub, then release to seek.
- **Sneak + right click** opens the full control screen:
  - timeline, ±10 s, stop and volume
  - loop and subtitles
  - media selection, landscape/portrait and speaker unlinking

Audio is stereo and fades with distance, and is silent 16 blocks from the screen. Linked speakers have their own range.

Media can be a video, an audio file or an **image** (PNG, JPEG, WebP, GIF...), either a local file or a URL. URLs go
through yt-dlp; direct links to media files are opened by ffmpeg, so they also work without yt-dlp.

Pausing a singleplayer game pauses every screen too, and the control overlay waits with it.

A screen showing a picture (a video, paused or not, or an image) glows with light level 15. The light leaves through
its front and sides, not its back.

**Projections** are a video setting (Options > Video Settings > Projections):

- **Fancy** (default): the picture falls on every block face the beam reaches, with shadows. It is recomputed when the
  blocks in front of the projector change (at most every 3 seconds) by a compute shader: on the Vulkan renderer it
  runs on a small Vulkan device of its own, on the OpenGL renderer it uses OpenGL 4.3 compute shaders. Without either,
  the same computation runs on the CPU.
- **Fast**: only faces turned straight towards the projector, on the first block along each line of the beam.

**Subtitles** are a per-player setting. For online videos they come from the video itself. For local files, put a
`.srt`, `.vtt` or `.ass` file next to the video with the same name, for example `movie.en.srt` next to `movie.mkv`.

**Local files** are identified by their SHA-256 hash, not by their path. Every player who wants to watch must pick
their own copy of the same file. When someone sets a local file, other players see "Local file needed" until they
select a matching file.

## Requirements

- Fabric Loader 0.20.1 or later and Fabric API.
- [ffmpeg](https://ffmpeg.org) to decode video, and [yt-dlp](https://github.com/yt-dlp/yt-dlp) for online videos.
  - If they are on your `PATH`, the mod uses them.
  - On Windows, the mod ships slim builds of both and falls back to them.
  - On other systems, install them with your package manager. The mod tells you in chat the first time it needs a
    tool it cannot find.
- Only clients need ffmpeg and yt-dlp. Servers just keep track of what is playing.

## How it works

- **Sync.** Each screen stores an anchor: "the video was at offset X at server time T", plus a state (playing, paused,
  ended or stopped). The anchor is sent to clients only when the block entity is first sent and whenever the state
  changes.
  - Clients estimate the server clock with a few ping/pong round trips, keep the lowest-latency sample, and advance it
    on a monotonic clock. Every client works out the same position from the same anchor, so they cannot drift apart.
  - Audio starts sample-accurately at the clock's position and then follows it by playing up to 2 % faster or
    slower, so corrections are inaudible.
- **Decoding.** ffmpeg runs as a separate process with `-hwaccel auto`, so it decodes on the GPU when it can. The
  frames go into a texture created through Minecraft's render device, which works on both the Vulkan and OpenGL
  backends. Video is drawn at its source resolution, up to a configurable limit (1080p by default).
- **Range.** Beyond the block entity render distance, screens stop decoding and show the plain black block model.
  Audio keeps playing only while you are within range of the screen or one of its speakers.
- **Online streams.** Stream URLs from yt-dlp are checked before use (YouTube sometimes hands out URLs that stop after
  the first megabyte) and resolved again if they fail during playback.

The client options are in `config/rfilm-client.json`:

- `subtitles`
- `subtitleLanguage`
- `maxVideoHeight`
- `hardwareDecoding`
- `screenViewDistance`
- `projection` (`FANCY` or `FAST`, also in the video settings)

## Building and testing

```sh
./gradlew build              # compiles the mod and runs the unit tests (including the mixin audit)
./gradlew runGameTest        # server gametests; report in build/gametest/report.xml
./gradlew runClientGameTest  # client gametest with screenshot comparisons; screenshots in build/run/clientGameTest/screenshots
./gradlew runClientGameTest -PgraphicsBackend=opengl  # the same on the OpenGL renderer (also works for runClient)
./gradlew runDatagen         # regenerates models, blockstates, loot tables, recipes and tags into src/main/generated
```

Java 25 is required. The language file (`assets/rfilm/lang/en_us.json`) is written by hand. All other resources and
data are generated.

The client gametest compares its screenshots against the templates in `src/gametest/resources/templates/`. A missing
template is written there on the next run; delete one to re-record it, and look at it before committing.

The Windows binaries in `bundled/windows/` are stored with Git LFS.

## License

The mod is licensed under the GNU Lesser General Public License v3.0 (`LICENSE`). The
programs in `bundled/windows/` are **not** covered by that license. See
[`bundled/windows/LICENSES.md`](bundled/windows/LICENSES.md) for their terms. The mod only runs them as separate
processes and never links against them.
