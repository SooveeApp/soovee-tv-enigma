# Parts made by others

| Part | Where | Licence |
|---|---|---|
| [OpenRedButton (ORB)](https://github.com/OpenRedButtonProject/orb), the page side only | `app/src/main/assets/hbbtv/hbbtv.js`, `player.js`, `player.html` | Apache 2.0, `LICENSE-ORB.txt` there |
| [dash.js](https://github.com/Dash-Industry-Forum/dash.js), as packed with ORB | inside `player.js` | BSD 3-Clause, its text is kept in the file |
| [mpegts.js](https://github.com/xqq/mpegts.js) 1.8.2 | `app/src/main/assets/hbbtv/mpegts.js` | Apache 2.0, `LICENSE-MPEGTS.txt` there |
| [Manrope](https://github.com/googlefonts/manrope) | `app/src/main/res/font/manrope.ttf` | SIL OFL 1.1, `LICENSE-Manrope-OFL.txt` |
| [AndroidX Media3](https://github.com/androidx/media): ExoPlayer with HLS, DASH, SmoothStreaming and RTSP, and the AndroidX, Guava and Kotlin libraries it needs | downloaded by the build | Apache 2.0 |
| [XZ for Java](https://github.com/tukaani-project/xz-java) 1.10 | downloaded by the build | 0BSD |

`hbbtv.js` and `player.js` are ORB's files joined together with ours from `tools/hbbtv`; see `tools/hbbtv/build.sh`.

Names of stations, receivers and televisions belong to their owners. This project is not connected with any of them.
