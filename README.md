# FLM Recorder 0.1.0 (Fabric, Minecraft 1.21.11)

**Status: not yet built into a JAR and never run inside Minecraft.** The video engine is tested; the
in-game part is written but untested. Treat the first build as a test build.

## 1. Get the JAR (GitHub builds it for you)
1. Unzip this project. Create a new repository on github.com.
2. Upload **the contents** of the `flm-recorder` folder (Add file > Upload files).
3. Check that `.github/workflows/build.yml` is in the repository. Phones often skip folders starting
   with a dot: if it is missing, use Add file > Create new file, type that path, and paste the file.
4. Open the **Actions** tab, run **build**, and download the `flm-recorder-jar` artifact. Unzip it.
5. If the build fails, send me the red error lines from the log.

On a PC with JDK 25 and internet access: `./gradlew build`, output in `build/libs/`.

## 2. Install in MJ Launcher
Menu names differ between launcher versions; these steps are not verified on MJ Launcher.
1. Create a **Fabric 1.21.11** profile with Fabric Loader **0.19.5** or newer, using Java 21.
2. Put `flm-recorder-0.1.0.jar` and **Fabric API 0.141.7+1.21.11** (or a newer 1.21.11 build) into that
   profile's `mods` folder.
3. Suggested for a Nokia 3.4: render distance 4 to 6, capture 240p at 20 FPS, and leave a good part of the
   3 GB RAM to Android. 1.21.11 itself is heavy for this phone.

## 3. Record
- Open the pause menu and tap **FLM Recorder**, or press F8.
- F6 starts/stops, F7 pauses/resumes. On touch, map custom launcher buttons to these keys.
  The HUD shows REC, time and FPS. It cannot be tapped; the tappable Pause button is in the FLM menu.
- Captured: the world and your hand, as seen. **Not captured: HUD, hotbar, chat, inventory screens, sound.**
- Camera position and rotation are saved alongside the frames.

## 4. Export
Output folder: `<game folder>/flmrecorder/videos`.

| | Export recorded video | Re-render camera path |
|---|---|---|
| Source | captured frames | the world, drawn again |
| 60/120 FPS | in-between frames are **estimated** | every frame is rendered |
| Render distance, clouds, particles, shadows, lighting, FOV | cannot change | can change |
| Blocks, mobs, players, hand | as recorded | world **as it is now**; no hand |
| Where | anywhere | singleplayer, same dimension, near the path |

- **Replay Editor:** timeline, play, step, Set In / Set Out to trim (applies to both exports).
- Do not touch the game during a re-render. Progress shows in the FLM menu; cancel there.
- Smoothing/shake: the recorded-video export shifts and crops slightly (rotation only). The re-render
  smooths the actual camera path.
- Video is scaled to 16:9 720p or 1080p with black bars if needed. Upscaling adds no detail.

### MP4 (H.264)
The mod writes **Motion-JPEG AVI**, plus a `_to_mp4.sh` script. To convert in Termux:
`pkg install ffmpeg`, go to a folder containing the AVI and script, then `sh NAME_to_mp4.sh`.
If you have an ffmpeg that the game is allowed to execute, set `ffmpegPath` in
`config/flmrecorder.properties` and the mod converts automatically. Android usually blocks this.
Long exports are split into parts of about 1 GB.

## 5. Interpolation limits
Invented frames are guesses, not captured frames. Expect smearing or doubling around the hand, fast mobs,
edges entering the screen, particles, water and fine leaves. At 20 FPS to 120 FPS, about five of every six
frames are estimated. Badly matched blocks copy the nearer real frame, so motion can stutter there.
Scene cuts and stalls longer than 250 ms are not interpolated.

## 6. Testing report
Run here (Linux server, Java 21), `CoreTests`: 17 passed, 0 failed.
- File format, crash-truncated files, camera path maths, motion estimation, scene cuts, AVI splitting,
  trim, cancel, missing-ffmpeg handling.
- ffprobe confirmed 1280x720 at 30/60/120 FPS, a 1920x1080 export, and an H.264 MP4 at 120 FPS.
- Synthetic camera pan, PSNR: motion compensated 84 dB, blend 27 dB, duplicate 17 dB.
  A clean pan is the **best case**; real gameplay will score far lower.
- 1 s of video at 720p120 took about 4 s on the server. A Nokia 3.4 will be much slower (not measured).

Also checked: all sources compile against hand-written stand-ins for the Minecraft and Fabric classes;
main hook names were looked up in Yarn 1.21.11 mappings and Fabric API sources. The stand-ins can be wrong
in the same way my code is.

**Not tested:** Gradle build, mod loading, mixins, frame capture, camera re-render, any screen, Android,
MJ Launcher, memory use, FPS impact.

### First test on the phone
1. Game starts with the mod. 2. Record 10 s while turning, then stop. 3. Editor shows the frames,
right way up, with correct colours and your hand. 4. Export 720p 30. 5. Export 120. 6. Re-render 5 s
in singleplayer and check your settings are restored afterwards.
If it crashes, send `latest.log`.

## 7. Known limitations / not implemented
- **Not implemented:** shader selection, anti-aliasing, simulation distance, graphics preset, audio,
  world/chunk storage, entity or block replay.
- Full replay of a past world (mobs and block changes, like ReplayMod or Flashback) is not included.
  It needs recording all game packets and playing them back, a much larger system.
- Recording skips frames under load or low memory; video timing stays correct.
- JPEG encoding relies on Java's ImageIO. If the launcher's Java lacks it, Start Recording says so.
- Sodium, Iris and other renderer mods are untested with the capture hook.
- A force-closed game during a re-render may leave the replay's video settings applied.
- Storage, rough estimate: recording about 1 MB per second; 720p/1080p AVI many times that.

## Running the tests
`./gradlew coreTest`, or without Gradle:
```
javac -d out $(find src/main/java/dev/flm/recorder/core src/test -name '*.java')
java -cp out dev.flm.recorder.core.CoreTests
```
