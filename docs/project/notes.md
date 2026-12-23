# Technical notes

Findings that cost time to learn and are not obvious from the code.

## Cast

- Google displays (Nest Hub) show no pause or stop buttons for playback through the Default Media
  Receiver, neither for silence nor for a sound. Do not build on buttons at the device.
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
