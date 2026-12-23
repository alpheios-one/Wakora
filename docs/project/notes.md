# Technical notes

Findings that cost time to learn and are not obvious from the code.

## Cast

- Google displays (Nest Hub) show no pause or stop buttons for playback through the Default Media
  Receiver, neither for silence nor for a sound. Do not build on buttons at the device.
- With video (a live HLS stream from the phone) the same display shows pause and skip 30 s back
  and forward, still no stop button. Pause arrives as paused, a skip as a short pause and play
  again; the live window is a few seconds, so a skip changes nothing. Probe of 23.12.2026.
- The Default Media Receiver plays live HLS from the phone (MPEG-TS, H.264 and AAC) once the
  playlist allows any origin (CORS). The device takes about 5 s from loading to playing.
- A device that loses power is reported by the Cast library only after about 25 s (suspended) and
  41 s (ended); Wi-Fi off on the phone is reported at once. Wakora's own check (status every 2 s)
  is faster; with video the device also stops fetching pieces.
- The phone's own encoder (MediaTek) kept 30 pictures a second for minutes without warming up;
  it set key frames less often than asked and stayed below the asked bit rate.
- A Nest Hub has two volumes. The one set over Cast (`CastSession.setVolume`) is taken and
  confirmed (`onVolumeChanged`, route volume of 50), but does not change what is heard; the one set
  at the device or in the Google Home app changes what is heard and is not reported over Cast.
  Measured on 23.12.2026 with the microphone; Night mode was off. On a Nest Audio the Cast volume
  works (androidx/media pull request 2279).
- `EXTRA_PLUGGED` names the charger also with a full battery (status full or charging at 100 %);
  wireless chargers are reported within seconds of laying the phone down or taking it away.
- "Hey Google, stop" arrives as a session end with code 2055, which `CastStatusCodes` does not
  list; Wakora names it `CastDevices.STOPPED_BY_VOICE`.
- Only one alarm may hold a cast device at a time: the early-dismiss window of a later alarm waits
  while another alarm rings on the same device (`CastWindowGate`).

## Home network

- On Android 17, every connection into the home network times out without the
  `ACCESS_LOCAL_NETWORK` permission ("Nearby devices"), which adb cannot grant.
- Android does not resolve short host names without a domain. `.local` names resolve, but IPv6 is
  tried first, which some smart home hubs do not answer on their HTTPS port. The IPv4 address
  works.

## Release pipeline

- Creating the GitHub release at the end of a release run can fail with HTTP 403 for a while
  (seen on 23.12.2026 for 0.4.18 and 0.4.19). The Play upload has happened by then. Do not rerun
  the job: the version code is already used and Play refuses it.
- Runs share one concurrency group: when several merges come quickly, a waiting run is replaced
  by the next one, so a version may never be uploaded on its own (0.4.20); the next version
  contains it.
