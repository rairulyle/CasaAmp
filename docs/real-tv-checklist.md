# Real TV checklist: this TV as a speaker

The steps below cover everything in plan 4 that only the real Music Assistant server and the real TV can show. The emulator and the dev server cannot: the dev server has no Sendspin endpoint and plays no audio. Run them with a **debug** build (release builds keep the audio module's logs out of logcat), on the TV, signed in to your own server.

Each step gives what to do, what you should see, and what a failure most likely means. Where a step fails, capture a log (see the end) before trying again.

## 0. Before you start

- Build and install: `./gradlew :androidApp:installDebug` with the TV connected over `adb`.
- Know the TV's name: the Android device name (Settings, Device Preferences, About, Device name). The app uses it for the speaker the first time it runs.
- Have Music Assistant's own web UI open on a phone or computer.
- A receiver or soundbar on the TV: note its volume. The app must never change it.

## 1. The "This TV" row on first run

1. Open CasaAmp, sign in, open the Speakers panel.
2. Expected: a "This TV" row at the top with the TV's name and "Connecting…" while the speaker connects, then the same row as a normal speaker (volume, check mark when selected) once Music Assistant lists it, within about 10 seconds. The list does not jump when the placeholder row turns into the listed row.
3. If it shows a reason instead:
   - "This TV can't open its audio connection to the server. Check that the server's address passes /sendspin." The audio link failed four times in a row. Most likely a reverse proxy that does not forward `/sendspin` as a WebSocket (see step 18), or the server's Sendspin provider is off.
   - "Music Assistant didn't accept this TV as a speaker." The server refused the pairing or the token. Sign out and in again; if it persists, check the server log for Sendspin authentication errors.
   - "This server's version doesn't work with this TV's speaker." The server is older than the app supports. Update Music Assistant.
   - "Music Assistant hasn't listed this TV as a speaker." The audio link is up but the player never appeared in the player list. Most likely the server registered it as a hidden protocol player: check the server log for the client's product name.
   - "This TV's audio couldn't be set up." The TV refused the audio output. Restart the TV and try again.
4. If the server lists the player but it is unavailable, the row shows the same reason as above instead of a plain "Unavailable". This can be produced once the TV has been registered: do step 18 (a proxy that blocks `/sendspin`) after the TV has played once, so Music Assistant still lists the player but cannot reach it. Otherwise check it only if it happens. Failure: a plain "Unavailable" row while the reason is known means the placeholder decision did not see the listed row as this TV's.

## 2. Pairing

1. On first run nothing asks you to pair: the TV pairs silently with your Music Assistant sign-in.
2. Expected: no prompt in the app or in Music Assistant, and step 1 ends with the listed row.
3. Failure: "Music Assistant didn't accept this TV as a speaker." (see step 1). A log with `Sendspin.SilentPairing` or `Sendspin.PairingHandler` errors confirms it.

## 3. The TV in Music Assistant's own speaker list

1. In Music Assistant's web UI, open the player list.
2. Expected: a player with the TV's name. Music Assistant marks app players as hidden for other clients by default, so it may only appear after you enable showing hidden players (or in the player settings), while CasaAmp on the TV always lists it as "This TV".
3. Failure: not there at all, even with hidden players shown, while CasaAmp shows "Connecting…" or a reason. The audio link never connected: see step 1.

## 4. Play an album on the TV

1. In CasaAmp select "This TV" in the Speakers panel, open an album and play it.
2. Expected: sound from the TV (or its receiver) within a few seconds; the mini player and Now Playing show the track and move on.
3. Failure: the track shows as playing but there is no sound. Most likely the audio output: check the TV's sound output setting, then capture a log (`Sendspin.AudioScheduler`, `Sendspin.AudioPipeline`).

## 5. The quality badge

1. With an album in FLAC playing on this TV, look at the quality badge in Now Playing.
2. Expected: FLAC with 16 or 24 bits and 44.1 or 48 kHz, matching what the TV decodes (24-bit only on Android 12 and newer). A 96 kHz source shows 48 kHz: the TV asks for the standard rates. The badge is hidden when another speaker is selected.
3. Seek forward and back with the progress bar or the media keys. Expected: the badge stays and keeps the same values.
4. Failure: no badge while sound plays (the decoder was not reported), or the badge vanishes after a seek. Capture a log around the seek.

## 6. Volume from Music Assistant

1. In Music Assistant's web UI, move the TV player's volume slider down and up, and mute and unmute it.
2. Expected: the loudness follows smoothly, without clicks or pops; CasaAmp's speaker row shows the same level. The receiver's or the TV's own volume does not move.
3. Failure: clicks on every change (the gain ramp is not applied), or the receiver's volume changes (the app touched the system volume, which it must never do).

## 7. Notification permission

1. On a fresh install (or after clearing the app's data), start playback on this TV for the first time with the app open.
2. Expected on Android 13 and newer: the system asks once whether CasaAmp may post notifications. Music plays whatever you answer. Refuse it, stop, play again, leave and reopen the app: it is never asked again. Older Android versions never ask.
3. Failure: asked on every play (the "asked" flag is not stored), or music stops when refused (playback wrongly depends on the permission).

## 8. The notification and the system's now-playing card

1. With music playing on this TV, press Home, then open the system's notifications or now-playing card (on Google TV: hold Home, or the notification panel in Settings).
2. Expected: the current track's title, artist and album line and its artwork; play/pause, next and previous controls that act on this TV.
3. Failure: no card at all (the media session is not registered with the service), no artwork (the artwork address cannot be loaded from the TV, for example a server that needs sign-in for images), or no next/previous (the session does not advertise them for a queue).

## 9. Leave with Home mid-song, and leave it for an hour

1. With music playing on this TV, press Home on the remote.
2. Expected: the music keeps playing without a gap, through track changes. Leave it for an hour: it is still playing, without drops.
3. Failure: the music stops on Home, at a track change or later. The service was not in the foreground: run the service check below and capture a log; look for `PlaybackService` lines ("refused to put playback in the foreground").

## 10. Media keys from the launcher

1. Still on the launcher with music playing on this TV, press play/pause, next and previous on the remote (or the media buttons of a keyboard or a phone remote app). Fast-forward and rewind if the remote has them.
2. Expected: each key acts once on this TV's own player: pause, resume, next track, previous track, 10 s skips. A single press never skips two tracks.
3. Failure: keys do nothing (another app holds the media session, or the session did not start), or a press acts twice. Capture a log.
4. Back in CasaAmp, the media keys act on whichever speaker is selected in the app, as before; none acts on this TV unless it is the selected speaker.

## 11. Pause from the launcher, play again 20 seconds later

1. With music playing on this TV and CasaAmp in the background, press play/pause on the remote to pause. Wait 20 seconds. Press play/pause again.
2. Expected: the music resumes where it paused, and keeps playing.
3. Failure: the key does nothing (the media session went away on the pause) or the music starts and stops again at once (the service had left the foreground, so the app paused it as unprotected).

## 12. Resume from Music Assistant while the app is in the background

1. Pause this TV from CasaAmp, press Home, and within a minute press play for the TV player in Music Assistant's own web UI.
2. Expected: the music resumes and keeps playing.
3. Failure: it starts and stops again at once: the service was no longer in the foreground. Capture a log.

## 13. Playback started from elsewhere within a minute of a pause

1. Pause this TV in CasaAmp, press Home, wait about 10 seconds, then start playback on this TV from Music Assistant's web UI or another device.
2. Expected: the music plays and keeps playing. For a minute after a pause the service stays in the foreground, so playback that resumes then is protected.
3. Failure: it starts and stops again at once (the service left the foreground right after the pause; check with the service check in step 15).

## 13b. Playback started from elsewhere with no recent pause

1. Open CasaAmp without playing anything on this TV (or pause it and wait more than a minute with the app still open), then press Home and, within 30 seconds, start playback on this TV from Music Assistant's web UI or another device.
2. Expected: the music starts and is paused again about two seconds later (the TV cannot keep playing safely when playback begins while the app is in the background and the service is not in the foreground). Open CasaAmp and press play: it plays.
3. Failure: it keeps playing in the background (it may be cut off later without warning), or it does not play after reopening the app.

## 13c. Home right after pressing play

1. In CasaAmp, press play on this TV and press Home within a second.
2. Expected: the music keeps playing.
3. Failure: it pauses after about two seconds. The service's promotion to the foreground was not seen in time: run `adb shell dumpsys activity services com.skullpluggery.casaamp` and capture a log.

## 13d. The server restarts while this TV plays in the background

1. With music playing on this TV and CasaAmp in the background, restart the Music Assistant server.
2. Expected: the audio stops with the server. When the server is back, the TV reconnects on its own and stays paused until you resume it (from the launcher's play key within a minute, from Music Assistant, or from the app).
3. Failure: the TV never reconnects (check the "This TV" row after opening the app), or the app crashes.

## 14. Pause, leave, wait a minute: the speaker drops out

1. Pause the music on this TV, then press Home.
2. Wait a little over one minute.
3. Expected: the TV player goes unavailable or disappears in Music Assistant's web UI. (A speaker left while not playing drops after 30 seconds; one that stopped playing in the background drops 60 seconds after it stopped.) The notification is gone.
4. Failure: it is still available after two minutes. Capture a log: the speaker was not switched off.

## 15. Service and Wi-Fi lock checks

Run these from a computer with the TV connected over `adb`:

- `adb shell dumpsys activity services com.skullpluggery.casaamp`: while the app is open and signed in, a `ServiceRecord` for `PlaybackService`; while music plays, it shows `isForeground=true`; after a pause it stays in the foreground for about a minute, then the service is gone once the speaker drops out. No record on the sign-in screen.
- `adb shell dumpsys wifi | grep -i casaamp`: a lock named `CasaAmp:Playback` while music plays; none a moment after pausing. (A TV on Ethernet may show no lock at all.)
- Failure: no foreground while playing (media3 never promoted the service: background playback is at risk), or a lock still held after pausing (a leak: battery and radio stay on).

## 16. Reopen: the speaker returns

1. Open CasaAmp again.
2. Expected: "This TV" connects again within about 10 seconds and Music Assistant lists it as available.
3. Failure: it stays on "Connecting…" or a reason. See step 1.

## 17. Pull the network for 20 seconds

1. Play an album on this TV, then unplug the network cable (or turn Wi-Fi off on the router) for 20 seconds and reconnect.
2. Expected: the music plays on from its buffer for a while. If the buffer runs dry, the music stops and the queue is paused in Music Assistant; once the network is back, the speaker reconnects within a few seconds and pressing play resumes it. The app never crashes and the remote side of the app comes back on its own.
3. Failure: the speaker never reconnects (stays on "Connecting…" or a reason after the network is back), or playback resumes on its own at a different place. Capture a log covering the drop.

## 18. A reverse proxy that does not pass `/sendspin`

Only if you reach Music Assistant through a reverse proxy.

1. Sign in through the proxy's address with the proxy set to not forward `/sendspin` (or note what happens with your usual setup).
2. Expected: the app works as a remote; the "This TV" row shows "This TV can't open its audio connection to the server. Check that the server's address passes /sendspin." after a few attempts.
3. Fix: forward `/sendspin` to Music Assistant as a WebSocket, the same way as `/ws`. After reopening the app the speaker connects.

## Capturing a log

With the TV connected over `adb` and the app running:

```sh
adb logcat -c
adb logcat -v time --pid=$(adb shell pidof -s com.skullpluggery.casaamp) > casaamp.log
```

Reproduce the problem, stop the capture with Ctrl+C, then look for the audio module's lines with `grep "Sendspin" casaamp.log` (tags such as `Sendspin.Player`, `Sendspin.ConnectionSupervisor`, `Sendspin.AudioScheduler`, `Sendspin.PairingHandler`) and the service's with `grep "PlaybackService" casaamp.log`. If the app restarted, run the second command again: the process id changes. Remove your server's address from the log before you share it.
