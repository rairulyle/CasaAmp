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
   - "This TV can't open its audio connection to the server. Check that the server's address passes /sendspin." The audio link failed four times in a row. Most likely a reverse proxy that does not forward `/sendspin` as a WebSocket (see step 12), or the server's Sendspin provider is off.
   - "Music Assistant didn't accept this TV as a speaker." The server refused the pairing or the token. Sign out and in again; if it persists, check the server log for Sendspin authentication errors.
   - "This server's version doesn't work with this TV's speaker." The server is older than the app supports. Update Music Assistant.
   - "Music Assistant hasn't listed this TV as a speaker." The audio link is up but the player never appeared in the player list. Most likely the server registered it as a hidden protocol player: check the server log for the client's product name.
   - "This TV's audio couldn't be set up." The TV refused the audio output. Restart the TV and try again.
4. If the server lists the player but it is unavailable, the row shows the same reason as above instead of a plain "Unavailable".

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

## 7. Leave with Home mid-song

1. With music playing on this TV, press Home on the remote.
2. Expected: the music keeps playing without a gap. Wait at least two tracks: it carries on.
3. Failure: the music stops on Home or a minute later. The playback service did not start or was refused: capture a log and look for `PlaybackService` warnings ("could not be started in the foreground", "refused to keep playback in the foreground").

## 8. Media keys from the launcher

1. Still on the launcher with music playing on this TV, press play/pause, next and previous on the remote (or the media buttons of a keyboard or a phone remote app). Fast-forward and rewind if the remote has them.
2. Expected: each key acts once on this TV's own player: pause, resume, next track, previous track, 10 s skips. A single press never skips two tracks.
3. Failure: keys do nothing (another app holds the media session, or the session did not start), or a press acts twice. Capture a log.
4. Back in CasaAmp, the media keys act on whichever speaker is selected in the app, as before.

## 9. Pause, leave, wait a minute: the speaker drops out

1. Pause the music on this TV, then press Home.
2. Wait a little over one minute.
3. Expected: the TV player goes unavailable or disappears in Music Assistant's web UI. (A speaker left while not playing drops after 30 seconds; one that stopped playing in the background drops 60 seconds after it stopped.)
4. Failure: it is still available after two minutes. Capture a log: the speaker was not switched off.

## 10. Reopen: the speaker returns

1. Open CasaAmp again.
2. Expected: "This TV" connects again within about 10 seconds and Music Assistant lists it as available.
3. Failure: it stays on "Connecting…" or a reason. See step 1.

## 11. Pull the network for 20 seconds

1. Play an album on this TV, then unplug the network cable (or turn Wi-Fi off on the router) for 20 seconds and reconnect.
2. Expected: the music plays on from its buffer for a while. If the buffer runs dry, the music stops and the queue is paused in Music Assistant; once the network is back, the speaker reconnects within a few seconds and pressing play resumes it. The app never crashes and the remote side of the app comes back on its own.
3. Failure: the speaker never reconnects (stays on "Connecting…" or a reason after the network is back), or playback resumes on its own at a different place. Capture a log covering the drop.

## 12. A reverse proxy that does not pass `/sendspin`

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
