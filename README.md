![rfilm icon](src/main/resources/assets/rfilm/icon.png)

# Redstone Film (rfilm)

A mod which adds working TVs, billboards, a projector, and a phone, on which you can watch real videos from the internet and local video files.

The technology in this mod works with redstone rather than electricity. Rather than light emitting diodes, Minecraft already has a light emitting NOT gate (the redstone torch). All that's left is to color these in different colors than red. Craft a technicolor torch with red, green, and blue stained glass on top of a redstone torch. Craft the technicolor torch with a blaze rod to make a zillion technicolor torches. Then craft a zillion technicolor torches in various ways to make the different blocks in this mod.

For online videos, the URL is shared for all clients, and they each fetch the video from the internet themselves using `yt-dlp`. For local video files, each player needs to individually open the block's GUI and point it to a video file on their computer. If the video file is the same across all clients, it will play synchronously. The mod will remember previously opened video files and play them automatically if another player selects the same video again. Playing, pausing, seeking, and so on, is synchronized between all players as well. Static images work too if you insist on being dull.

The video player supports subtitles. For local files, any standard subtitle format (`.srt`, `.vtt`, etc.) is supported. If subtitles are enabled, the video player searches for subtitle files next to the video file.

## Gallery

![A billboard, a large TV, a small TV, and a projector, all playing the same video](gallery/screens.png)

Clockwise from top left: a billboard, a large TV, a projector, and a small TV, all playing the same video from YouTube. The projector is casting the picture onto the rough wall of a cave.

![A cyan technicolor torch and the technicolor torch GUI](gallery/technicolor_torch.png)

A technicolor torch set to cyan, next to the GUI used to pick its color.

## Requirements

- Fabric Loader and Fabric API.
- On Linux and MacOS, [ffmpeg](https://ffmpeg.org) and [yt-dlp](https://github.com/yt-dlp/yt-dlp) are required to be installed on the system for videos to work.
  - Slim builds of both are bundled with the mod for Windows, although if either is found on `PATH`, the version on `PATH` is used instead of the bundled version. This allows you to use a more up-to-date version than the bundled version if necessary.
  - They are only required on the client, not the server. Servers just keep track of what is playing, they don't need access to the video files themselves.

## Building and testing

```sh
./gradlew build              # compiles the mod and runs the unit tests (including the mixin audit)
./gradlew runGameTest        # server gametests; report in build/gametest/report.xml
./gradlew runClientGameTest  # client gametest with screenshot comparisons; screenshots in build/run/clientGameTest/screenshots
./gradlew runClientGameTest -PgraphicsBackend=opengl  # the same on the OpenGL renderer (also works for runClient)
./gradlew runDatagen         # regenerates models, blockstates, loot tables, recipes and tags into src/main/generated
```

The Windows binaries in `bundled/windows/` are stored with Git LFS.

## License

The mod is licensed under the GNU Lesser General Public License v3.0 (`LICENSE`). The
programs in `bundled/windows/` are **not** covered by that license. See
[`bundled/windows/LICENSES.md`](bundled/windows/LICENSES.md) for their terms. The mod only runs them as separate
processes and never links against them.
