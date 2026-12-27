# Technical notes

Findings that cost time to learn and are not obvious from the code.

## Cast

- Google displays (Nest Hub) show no pause or stop buttons for playback through the Default Media
  Receiver, neither for silence nor for a sound. Do not build on buttons at the device.
- With video (a live HLS stream from the phone) the same display shows pause and skip 30 s back
  and forward, still no stop button. Pause arrives as paused, a skip as a short pause and play
  again; the live window is a few seconds, so a skip changes nothing. Probe of 23.12.2026.
- The display itself only knows pause; snoozing is Wakora's reading of it: pause while ringing
  snoozes, pause in the early-dismiss window ends the alarm early. After a pause Wakora closes the
  playback on the device, or the paused picture stays with a play button (seen on 24.12.2026).
- The Default Media Receiver plays live HLS from the phone (MPEG-TS, H.264 and AAC) once the
  playlist allows any origin (CORS). The device takes about 5 s from loading to playing.
- A device that loses power is reported by the Cast library only after about 25 s (suspended) and
  41 s (ended); Wi-Fi off on the phone is reported at once. Wakora's own check (status every 2 s)
  is faster; with video the device also stops fetching pieces.
- The phone's own encoder (MediaTek) kept 30 pictures a second for minutes without warming up;
  it set key frames less often than asked and stayed below the asked bit rate.
- A Nest Hub confirms a volume set over Cast (`CastSession.setVolume`, `onVolumeChanged`, route
  volume of 50). The slider in the Google Home app changes what it plays (measured on 23.12.2026
  with the microphone) but is not reported over Cast. Growing louder over Cast was seen on the
  Hub's slider and heard, with and without the clock video; in earlier tests the same evening it
  was confirmed but not heard, for reasons not known.
- `EXTRA_PLUGGED` names the charger also with a full battery (status full or charging at 100 %);
  wireless chargers are reported within seconds of laying the phone down or taking it away.
- "Hey Google, stop" arrives as a session end with code 2055, which `CastStatusCodes` does not
  list; Wakora names it `CastDevices.STOPPED_BY_VOICE`.
- A session just begun can end within 0.1 s with code 2156, also not in `CastStatusCodes`: three times
  out of three on 27.12.2026 with "Try it now", while the next connection 10 s later worked. Cause unknown.
  Seen again the same evening with 0.4.31: connecting again after a second worked, the phone did not take over.
- With two pieces of video (about 4 s) ahead a Nest Hub reports playing but keeps loading and stays
  nearly silent (27.12.2026); with five pieces, as ahead of a ring, it has enough.
- Pieces of the clock video varied by chance between two and three seconds. Mostly short ones left a
  Nest Hub about 9 s behind: it kept loading and stopped at the ring for 4.6 s; with three-second
  pieces it stayed about 15 s behind and played through (two rings on 27.12.2026). They are
  three seconds long now.
- The phone's video encoder (MediaTek) marks its output as full range (`color_range=pc`) and
  ignores `KEY_COLOR_RANGE`; a Nest Hub ignores that mark and shows the video as video range, so
  dark greys come out near black. The clock is therefore drawn in video range (16 to 235), while
  pictures (PNG) keep full range (stream checked with ffprobe on 24.12.2026).
- A bitmap drawn at half a pixel is smeared over two rows: the clock's cards are placed on whole
  pixels, or the fine lower edge and the digits lose sharpness (24.12.2026).
- While it plays a live stream, a Nest Hub reports its position in steps of about 5 s; the measured
  delay of the clock video swings between about 10 and 15 s with it (24.12.2026).
- Asked every 2 s, a Nest Hub reports its position in the clock video to about 15 ms, and it sounds
  about 170 ms earlier than that position says: in five rings with the phone's microphone next to
  both, the difference stayed within some 40 ms. Playing in step (`SyncedSound`) rests on this value;
  other devices were not measured (27.12.2026).
- A Nest Hub counts its position in a live stream from the first piece of the first playlist it gets.
  Connected late (measured with nine pieces made), it was off by the three pieces no longer listed:
  the sound was put in 9 s too early. The first playlist now sets position 0 (27.12.2026).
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
