# Backlog — 白い熊 応用管理

Work 白い熊 has parked rather than dropped. Newest first. Remove an item when it is done,
never when it is merely stale.

- **Send the load findings to the 自由作業盤 chat when it is free** (parked 2026-12-27; 白い熊
  is developing there and does not want it interrupted — send only on “send the 自由作業盤
  findings”). Measured over adb on 2026-12-27 at 22:13, one 8-second `top` sample, screen on,
  not charging, 1.1 of 8 cores busy in all:
  - `shiroikuma.jiyusagyoban` (pid 23355): 26.7 % of a core with
    `com.sysadmindoc.ruledeck.standby.StandbyActivity` resumed; the main thread alone 19.6 %
    (`DefaultExecutor` 1.4 %, `HeapTaskDaemon` 1.4 %); 589 MB resident; 38 min 38 s of CPU time.
  - It holds an `android.view.OrientationEventListener` on the accelerometer (uid 10211).
  - The sensor path cost about 25 % of a core beside that (`system_server` thread
    `SensorService` 10.4 %, `vendor.huawei.hardware.sensors@1.3-service` 12.8 %), and it is
    自由作業盤’s: `dumpsys sensorservice` at 22:19 shows the accelerometer `acc_s002_006`
    streaming every 4–5 ms for the listener `jr7` (pid 23355, uid 10211), registered with
    `samplingPeriod=5000us batchingPeriod=100000us` at 21:59:51 and again at 22:03:06 — each time
    the standby screen came up — and removed at 22:01:59. The hall sensor’s 1 ms rate (listener
    `vo2` of 自由作業盤 or `e81` of kxkb) is harmless: it reports on change only, its last event was
    four hours old.
  - 白い熊: the app manages many apps and activities, but 26.7 % looks very heavy — maybe it
    should be optimised.
  - The message asks that chat to measure in its own app first, report, and not build before
    白い熊 agrees.

## Done

- **Sweep all the sister repos for the progress-label mismatch** (added and completed
  2026-09-09). The sweep inverted the assumption it was written on: `"text"` is the family
  convention and 応用管理 was the only app reading `"result"`. Fixed here in `+027` rather than
  in 26 sister repos — see the landmine note in `CLAUDE.md`.
