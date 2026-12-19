# CabCam

A clean, ad-free, offline Android app for the LanchesteR-DVR dashcam (and other cams that Viidure
drives over the `192.168.169.1 /app/` HTTP API). No accounts, no cloud, no tracking. Plain HTTP is
allowed only to the camera's IP.

## Features
- **Live view** over RTSP (TCP) with tiny buffers for low latency, front/rear switch, fullscreen,
  auto-reconnect if the stream drops.
- **Clips**: front + rear paired per moment, stream any clip straight from the cam, multi-select and
  save to `Movies/CabCam`. Downloads run one at a time, resume when the cam allows, retry 4x.
- **Settings**: clip length, mic, timestamp, G-sensor (driving/parked), time-lapse, speaker,
  startup sound, rear mirroring, recording on/off.
- Pins itself to the cam's WiFi so Android doesn't route traffic over mobile data.

## Build
- **Android Studio**: open the folder, let it sync, Run.
- **GitHub**: push this repo; the *Build APK* workflow uploads `CabCam-apk` under Actions.

## Camera protocol (verified on firmware 20260129.182916)
| What | Request |
|---|---|
| Device info | `GET /app/getdeviceattr` |
| Live stream | `GET /app/enterrecorder`, then `rtsp://192.168.169.1` (port 554, TCP) |
| Switch live cam | `GET /app/setparamvalue?param=switchcam&value=0/1` |
| Clip list | `GET /app/getfilelist?folder=loop&start=0&end=N` → `info[].files[]{name,size(KB),createtime}` |
| Download | `GET http://192.168.169.1` + file `name` (e.g. `/mnt/card/video_front/…_f.ts`) |
| Settings | `GET /app/getparamitems?param=all`, `getparamvalue?param=all`, `setparamvalue?param=X&value=N` |

Clips are MPEG-TS (`.ts`). VLC and most players open them; Google Photos may not.
