# Real TV checklist: this TV as a speaker

These steps cover everything in plan 4 that only the real Music Assistant server and the real TV can show. The emulator and the dev server cannot: the dev server has no Sendspin endpoint and plays no audio, so the TV's audio path has never run before this session.

Plan on about an hour and a half for steps 0 to 24, then the hour-long soak (step 25). Do the steps in order, in one sitting. Each step is one action at a time; each gives what you should see and, if it goes wrong, what that most likely means. When something fails, write down the clock time and carry on unless the step says to stop: the session log (step 2) already holds what is needed.

Use a **debug** build: release builds keep every log line out of logcat. Debug and perf builds are an app of their own, "CasaAmp Dev" (`com.skullpluggery.casaamp.dev`), beside a release copy and with their own sign-in and speaker. Where a step says CasaAmp, it means CasaAmp Dev.

## 0. Before anything

1. **Turn the receiver's (or soundbar's, or the TV's own) volume well down** before anything plays on this TV. A wrong sample format would come out as full-scale noise. Bring it up slowly at the first play.
2. Note the receiver's volume. The app must never change it.
3. Connect the TV over `adb` from a computer (Git Bash works for every command below) and write down:
   - the Android version: `adb shell getprop ro.build.version.release`
   - the API level: `adb shell getprop ro.build.version.sdk` (24-bit audio is used from 31, Android 12)
   - the commit you install: `git rev-parse --short HEAD`
4. If CasaAmp Dev was ever installed on this TV, uninstall it (`adb uninstall com.skullpluggery.casaamp.dev`) so this session starts as a fresh install. If that old install had registered the TV in Music Assistant, its old player stays there: delete it in Music Assistant's player settings.
5. Build and install: `./gradlew :android-app:installDebug`. Do not uninstall, reinstall from scratch or clear the app's data again during the session: that gives the TV a new identity, leaves an orphan player in Music Assistant and repeats the pairing. (`installDebug` on top of an installed build keeps the app's data and identity; only step 7's 24-bit fallback needs it.)
6. Know the TV's name: Settings, Device Preferences, About, Device name. The app uses it for the speaker the first time it runs.
7. Have Music Assistant's own web UI open on a phone or computer, through the **same server address** the TV will use.

## 1. Pre-flight: the browser player through the same address

1. In Music Assistant's web UI (opened through the same address as the TV), turn on its own web player for that browser and play a track on it.
2. Expected: the browser plays. Music Assistant's web player uses the same Sendspin connection as the TV, so this proves the address (and any reverse proxy in front of it) passes `/sendspin`.
3. Failure: the browser player stays unavailable or silent. The proxy does not forward `/sendspin` as a WebSocket: fix that first (step 24 shows what the TV does in that case), or the TV will show "can't open its audio connection".
4. Stop the browser player.

## 2. Start the session log

Run these once, in their own terminal, and leave the last one running until step 40.

```sh
adb logcat -G 16M
adb logcat -c
adb logcat -v threadtime > casaamp-session.log
```

- Use Git Bash. In Windows PowerShell 5.1, `>` writes UTF-16, which is hard to search; there, use `adb logcat -v threadtime | Out-File -Encoding utf8 casaamp-session.log` instead.
- If the TV restarts or `adb` disconnects, the capture stops: start it again with `>>` instead of `>` so the file is kept. In PowerShell, append with `adb logcat -v threadtime | Out-File -Append -Encoding utf8 casaamp-session.log`.
- From now on, **write down the clock time** when you start each step. The log's times match the TV's clock.
- The lines that matter carry the tags `CasaAmp.Speaker`, `CasaAmp.Presence`, `CasaAmp.Service`, `CasaAmp.Selection` (this app's playback decisions) and `Sendspin.*` (the audio module, for example `Sendspin.ConnectionSupervisor`, `Sendspin.AudioScheduler`, `Sendspin.PairingHandler`). See them with `grep -E "CasaAmp\.|Sendspin\." casaamp-session.log`.
- The app's own lines never contain the token or the server's address, but the module's lines and the rest of the system's log can contain the server's address. **Keep every file from this session on your own machine; do not share it.**

## 3. The "This device" row on first run

1. Open CasaAmp, sign in, open the Speakers panel.
2. Expected: a "This device" row at the top with the TV's name and "Connecting…" while the speaker connects, then the same row as a normal speaker (volume, check mark when selected) once Music Assistant lists it, within about 10 seconds. The list does not jump when the placeholder row turns into the listed row. The log shows `status Connecting, wire …` then `own player listed after N refreshes`. Write down the `wire` value.
3. If it shows a reason instead:
   - "This device can't open its audio connection to the server. Check that the server's address passes /sendspin." The audio link failed four times in a row. Most likely a reverse proxy that does not forward `/sendspin` as a WebSocket (step 1 should have caught it), or the server's Sendspin provider is off.
   - "Music Assistant didn't accept this device as a speaker." The server refused the pairing or the token. Sign out and in again; if it persists, check the server log for Sendspin authentication errors.
   - "This server's version doesn't work with this device's speaker." The server is older than the app supports. Update Music Assistant.
   - "Music Assistant hasn't listed this device as a speaker." The audio link is up but the player never appeared in the player list (the log says `own player not listed after 4 refreshes`). Most likely the server registered it as a hidden protocol player: check the server log for the client's product name.
   - "This device's audio couldn't be set up." The TV refused the audio output. Restart the TV and try again.
4. Any reason row: press OK on it. Expected: it goes back to "Connecting…" and the speaker starts again from its first attempt (log: `restart requested`). Pressing Home and reopening the app retries too.
5. If the server lists the player but it is unavailable, the row shows the same reason as above instead of a plain "Unavailable". Check it only if it happens (step 24 can produce it). Failure: a plain "Unavailable" row while the reason is known means the placeholder decision did not see the listed row as this TV's.

## 4. Pairing, and the TV in Music Assistant's list

1. Nothing asks you to pair: the TV pairs silently with your Music Assistant sign-in.
2. Expected: no prompt in the app or in Music Assistant, and step 3 ends with the listed row.
3. Failure: "Music Assistant didn't accept this device as a speaker." (see step 3). `Sendspin.SilentPairing` or `Sendspin.PairingHandler` errors in the log confirm it.
4. In Music Assistant's web UI, open the player list. Expected: a player with the TV's name. Music Assistant marks app players as hidden for other clients by default, so it may only appear after you enable showing hidden players (or in the player settings), while CasaAmp on the TV always lists it as "This device".
5. Failure: not there at all, even with hidden players shown, while CasaAmp shows "Connecting…" or a reason. The audio link never connected: see step 3.

## 5. "This device" is the selected speaker

1. Look at the check mark in the Speakers panel.
2. Expected: on this fresh install, "This device" becomes the selected speaker by itself as soon as it is listed (you have not picked another speaker yet). The log has `default speaker waits for this TV: false`.
3. Failure: another room stays selected after the TV is listed. The own player's id was not stored, or the selection rule did not see it as this TV's: note the time.
4. (Later starts, for reference: when the app starts cold and nothing was ever picked, the mini player reads "Connecting…" for up to 8 seconds until this TV is listed, rather than picking another room first. Once you pick a speaker yourself, that pick always wins.)

## 6. First play on this TV, and the notification prompt

1. With the volume still low, open an album and play it on "This device".
2. Expected on Android 13 and newer: right at this first play the system asks once whether CasaAmp may post notifications. Answer **Don't allow**: music plays anyway, and the now-playing card of step 12 still appears (Android exempts media notifications from this permission). It is never asked again, including after the reopen in step 21 and the force-stop in step 24. Older Android versions never ask.
3. Expected: sound within a few seconds; bring the volume up slowly. The mini player and Now Playing show the track and move on.
4. Failure, notification: asked again later in the session (the "asked" flag is not stored), or music stops when refused (playback wrongly depends on the permission).
5. Failure, sound: the track shows as playing but there is no sound. Most likely the audio output: check the TV's sound output setting; look for `Sendspin.AudioScheduler` and `Sendspin.AudioPipeline` lines. Noise or distortion instead of music: see step 7's 24-bit fallback.

## 7. Right after the first play: the service and first snapshots

Do this before any Home press, with the music playing.

1. `adb shell dumpsys activity services com.skullpluggery.casaamp.dev > dump-1-services.txt`
2. Expected in it: a `ServiceRecord` for `PlaybackService` with `isForeground=true`. The log shows `service foreground=true`.
3. Failure: no `isForeground=true` while playing. media3 never promoted the service, so background playback is at risk: steps 13 to 18 will show how.
4. Collect the other snapshots:
   - `adb shell dumpsys media_session > dump-1-media-session.txt`
   - `adb shell dumpsys audio > dump-1-audio.txt`
   - `adb shell dumpsys media.audio_flinger > dump-1-audio-flinger.txt`
5. Write down what the receiver's display reports as its input format (for example PCM 2ch 48 kHz).

## 8. The quality line and the stream format

1. With a FLAC album playing on this TV and "Match this device's audio output" On (the default), look at the line under the title in Now Playing.
2. Expected: as step 29.1 describes, a silver `LOSSLESS` badge and the stream's format at the rate this TV's output runs at, never a gold `HI-RES` while Android's mixer plays it. The line shows for every speaker; with another speaker selected it describes that speaker's stream.
3. Seek forward and back with the progress bar or the media keys. Expected: the line stays and keeps the same values.
4. In Music Assistant's web UI, open this TV player's now-playing details. Expected with the matching On: PCM at 48 kHz and 16 bits on an output that runs at 48 kHz / 16-bit (FLAC at 16 bits on another 16-bit output), so the server made the one resample, as step 27.7 checks. With the matching Off (step 27.9): FLAC at 44.1 or 48 kHz, never a higher rate.
5. Failure, line: no badge and no format while sound plays, or the line stays empty after a seek. A moment without it at a track change is normal.
6. **If 24-bit audio is wrong** (noise or distortion on 24-bit albums only, while 16-bit albums play fine): in Settings, This device, set "Stream format" to FLAC and turn "24-bit audio" off, then play again. Write down that you did.

## 9. A 44.1 kHz album then a 48 kHz one in one queue

1. Queue a 44.1 kHz album and then add a 48 kHz album after it (Music Assistant shows each album's sample rate). Let the first one end, or skip to the last track and let it end.
2. Expected: the second album starts without noise, clicks or a long gap; the badge changes from 44.1 to 48 kHz.
3. Failure: noise or silence at the change (the module rebuilt the output for the new rate badly). The log's `Sendspin.AudioScheduler` lines around that time ("Format switch") show it.

## 10. Volume from Music Assistant and from CasaAmp

1. In Music Assistant's web UI, move the TV player's volume slider down and up, and mute and unmute it.
2. Expected: the loudness follows smoothly, without clicks or pops; CasaAmp's speaker row shows the same level. The receiver's or the TV's own volume does not move.
3. In CasaAmp's Speakers panel, go Right on the "This device" row to its arrow, press OK (or hold OK on the row) and set its volume to a level you will recognize (for example 40).
4. Expected: the loudness changes smoothly and Music Assistant's slider follows. The force-stop in step 24 (part 7) checks that the level survives a restart.
5. Failure: clicks on every change (the gain ramp is not applied), or the receiver's volume changes (the app touched the system volume, which it must never do).

Grouped with another room:

6. With music playing on this TV and "This device" selected, open the Speakers panel, go down to "Play together" and press OK on another room.
7. Expected: the room reads "Adding…", then is checked; it plays the same music in time with the TV; the "This device" row shows "+1" and the other room's row says "With" and this TV's name; this TV's sound carries on without a gap or noise.
8. Press OK on the checked room. Expected: it stops, and this TV plays on alone.
9. Failure: noise or a gap on this TV when the group forms or splits, or the TV drops out of the group by itself. Note the time.

## 11. Audio focus

1. With music playing on this TV, press the remote's Assistant or voice button, say nothing (or ask something short) and let it close.
2. Expected: the music pauses while the Assistant listens and resumes by itself afterwards. The log shows `pausing this TV: focus loss` then `resuming this TV: focus regained`.
3. Now start another app's audio (for example a YouTube video), then go back to CasaAmp.
4. Expected: the music pauses when the other app starts and does **not** resume by itself; play resumes it.
5. Failure: the music keeps playing over the other app (focus is not followed), or it resumes on its own after a pause you made yourself.

Grouped with another room (nothing but the real TV can show this: stand where you can hear both):

6. Play on this TV and add another room under "Play together" (step 10). Use an album whose tracks differ in sample rate if you have one. Press the remote's Assistant or voice button, wait about five seconds and let it close.
7. Expected: only this TV goes silent; the other room plays on without a gap. While it is silent, now playing and the Speakers panel's "This device" row say "Silent here". When the Assistant closes, this TV is heard again within about a second, at the same place in the song as the other room, and the words go. The log shows `silent in the group: focus loss` then `heard again in the group: the interruption is over`, and no `pausing this TV: focus loss`.
8. Listen for a minute. Expected: both rooms stay in time. An echo that does not go away means this TV came back out of step: note the time.
9. With the Assistant open, press Next in Music Assistant on another device; then again with Pause and Play there. Expected: the other room follows, nothing is heard over the Assistant, and this TV comes back on the right song.
10. Start a YouTube video on this TV and let the other room play through at least one track change. Expected: this TV plays only the video, the video never pauses by itself, and the other room plays on, also after more than a minute away from CasaAmp.
11. With the video still playing here, pause the group from the other room's side (Music Assistant on a phone) and play it again within a minute. Expected: the video goes on without a stop and without music over it; only the other room plays.
12. Go back to CasaAmp. Expected: the group plays, this TV is silent and says "Silent here", as another app took the sound for good. Pause and play **on this TV**: every room, with this TV, is heard and the words go. Do steps 10 and 12 again, but choose another album on this TV instead: it is heard here too.
13. Repeat step 6 with the other room as the one that leads (select it, play there, then add this TV). Expected: the same.
14. With the video playing again and this TV silent in the group, take the other room out of the group from Music Assistant. Expected: the video goes on without a stop and no music is heard; about two seconds later the log shows `focus loss passed on` and `pausing this TV: focus loss`. Play resumes it.
15. Group three rooms with another room as the leader and this TV silent behind a video. Take the **leading** room out of the group from Music Assistant. Expected: the remaining room plays on, and so does the video. If the remaining room stops, note the time: the log then shows `pausing this TV: focus loss`.
16. On a phone or foldable: do step 10, turn the screen off for ten minutes, then ask for music on it. Expected: the other room never stopped, and this device plays again at once.
17. Failure: the other room pauses, this device is heard over the Assistant, a video or a call, or it stays silent after the Assistant closed.

## 12. The notification and the system's now-playing card

1. With music playing on this TV, press Home, then open the system's notifications or now-playing card (on Google TV: hold Home, or the notification panel in Settings).
2. Expected: the current track's title, artist and album line and its artwork; play/pause, next and previous controls that act on this TV.
3. Failure: no card at all (the media session is not registered with the service; if it appears only after allowing notifications in the TV's app settings, the permission refused in step 6 is the cause, so note that), no artwork (the artwork address cannot be loaded from the TV, for example a server that needs sign-in for images), or no next/previous (the session does not advertise them for a queue).

## 13. Leave with Home mid-song

1. With music playing on this TV, press Home on the remote (if you are still on the launcher from step 12, you already did).
2. Expected: the music keeps playing without a gap, through a track change. The hour-long version of this is step 25.
3. Failure: the music stops on Home or at a track change. The service was not in the foreground: look in the log for `the system refused to put playback in the foreground` or `pausing this TV: unprotected start`.

## 14. Media keys from the launcher

1. Still on the launcher with music playing on this TV, press play/pause, next and previous on the remote (or the media buttons of a keyboard or a phone remote app). Fast-forward and rewind if the remote has them.
2. Expected: each key acts once on this TV's own player: pause, resume, next track, previous track, 10 s skips. A single press never skips two tracks.
3. Failure: keys do nothing (another app holds the media session, or the session did not start), or a press acts twice.
4. Back in CasaAmp, the media keys act on whichever speaker is selected in the app, as before; none acts on this TV unless it is the selected speaker.

## 15. Pause from the launcher, play again 20 seconds later

1. With music playing on this TV and CasaAmp in the background, press play/pause on the remote to pause. Wait 20 seconds. Press play/pause again.
2. Expected: the music resumes where it paused, and keeps playing.
3. Failure: the key does nothing (the media session went away on the pause) or the music starts and stops again at once (the service had left the foreground, so the app paused it as unprotected: the log says `pausing this TV: unprotected start`).

## 16. Resume from Music Assistant while the app is in the background

1. Pause this TV from CasaAmp, press Home, and within a minute press play for the TV player in Music Assistant's own web UI.
2. Expected: the music resumes and keeps playing.
3. Failure: it starts and stops again at once: the service was no longer in the foreground.

## 17. Playback started from elsewhere within a minute of a pause

1. Pause this TV in CasaAmp, press Home, wait about 10 seconds, then start playback on this TV from Music Assistant's web UI or another device.
2. Expected: the music plays and keeps playing. For a minute after a pause the service stays in the foreground, so playback that resumes then is protected.
3. Failure: it starts and stops again at once: the service left the foreground right after the pause (the log shows `service foreground=false` soon after the pause).

## 18. Playback started from elsewhere with no recent pause

1. Open CasaAmp without playing anything on this TV (or pause it and wait more than a minute with the app still open), then press Home and, within 30 seconds, start playback on this TV from Music Assistant's web UI or another device.
2. Expected: the music starts and is paused again about two seconds later (the TV cannot keep playing safely when playback begins while the app is in the background and the service is not in the foreground). The log says `pausing this TV: unprotected start, not promoted within 2000 ms`. Open CasaAmp and press play: it plays.
3. Failure: it keeps playing in the background. Most likely media3 did promote the service after all (the log shows `service foreground=true` within the two seconds): that is good news, but it may still be cut off later, so note it. If instead it does not play after reopening the app, the speaker had dropped out: check the "This device" row.

## 19. Home right after pressing play

1. In CasaAmp, press play on this TV and press Home within a second.
2. Expected: the music keeps playing.
3. Failure: it pauses after about two seconds. The service's promotion to the foreground was not seen in time: run `adb shell dumpsys activity services com.skullpluggery.casaamp.dev` and note the time.

## 20. Pause, leave, wait a minute: the speaker drops out

1. Pause the music on this TV, then press Home.
2. Wait a little over one minute.
3. Expected: the TV player goes unavailable or disappears in Music Assistant's web UI. (A speaker left while not playing drops after 30 seconds; one that stopped playing in the background drops 60 seconds after it stopped.) The notification is gone. The log shows `speaker wanted=false`, `config off: not wanted` and `service destroyed`.
4. Wi-Fi lock check, from the computer: `adb shell dumpsys wifi | grep -i casaamp` shows a lock named `CasaAmp:Playback` while music plays and none a moment after pausing. (A TV on Ethernet may show no lock at all.)
5. Failure: still available after two minutes (the speaker was not switched off), or a lock still held after pausing (a leak: battery and radio stay on).

## 21. Reopen: the speaker returns

1. Open CasaAmp again.
2. Expected: "This device" connects again within about 10 seconds and Music Assistant lists it as available.
3. Failure: it stays on "Connecting…" or a reason. See step 3.

## 22. The screensaver

The screensaver runs on top of the app, so Android treats it like leaving the app. Checked on the emulator: with CasaAmp open and idle, the log shows `app foreground=false` when the screensaver starts, then 30 seconds later `speaker wanted=false`, `config off: not wanted` and `service destroyed`; waking the TV brings the app back to the front and the speaker reconnects at once.

1. Idle: open CasaAmp with nothing playing on this TV and leave the remote alone until the screensaver starts (or start it from Settings, Screen saver, Start now, while CasaAmp is the app underneath). Wait a minute.
2. Expected: about 30 seconds after the screensaver starts, the TV player goes unavailable in Music Assistant, exactly as after Home. Press a key: the app is back and "This device" reconnects within about 10 seconds.
3. Still idle with the screensaver on: start playback on this TV from Music Assistant within those 30 seconds. Expected: it starts and is paused about two seconds later, as in step 18 (the screensaver counts as the background, and nothing promoted the service). This is the current rule, not a fault; note what you saw.
4. Playing: play an album on this TV in CasaAmp and let the screensaver start. Expected: the music keeps playing for as long as it plays, as after Home.
5. Failure: the music stops when the screensaver starts while playing (the service was not in the foreground; see step 7), or the TV never comes back after the screensaver (see step 21).

## 23. Sleep and wake, and the receiver

1. With music playing on this TV, put the TV to sleep with the remote's power button. Wait a minute. Wake it.
2. Expected: depending on the box, the music either keeps playing while the box stays awake behind a dark screen, or stops when the box suspends. After waking and opening CasaAmp, "This device" is listed again within about 10 seconds and play works. No crash.
3. Failure: after waking, the row stays on "Connecting…" or a reason (the audio link did not recover after the network came back), or the app crashed (the log shows `AndroidRuntime`).
4. With music playing on this TV, switch the receiver off, or switch it to another input. Wait 20 seconds, then switch it back.
5. Expected: the music pauses (the transient message may read "This device's audio output stopped. Paused.", or the log shows a focus loss), and it does **not** resume by itself when the receiver comes back. Play resumes it.
6. Failure: the music keeps playing into nothing, or it resumes by itself, or noise when the receiver comes back. Note the time: the log's `event PlaybackStopped(...)` line says what the module saw.

## 24. Network, server restart, force-stop, sign-out and the proxy

Pull the network for 20 seconds:

1. Play an album on this TV, then unplug the network cable (or turn Wi-Fi off on the router) for 20 seconds and reconnect.
2. Expected: the music plays on from its buffer for a while. If the buffer runs dry, the music stops with "This device's audio connection fell behind. Paused." and the queue is paused in Music Assistant; once the network is back, the speaker reconnects within a few seconds and pressing play resumes it. The app never crashes and the remote side of the app comes back on its own.
3. Failure: the speaker never reconnects (stays on "Connecting…" or a reason after the network is back), or playback resumes on its own at a different place.

The server restarts while this TV plays in the background:

4. With music playing on this TV and CasaAmp in the background, restart the Music Assistant server.
5. Expected: the audio stops with the server. When the server is back, the TV reconnects on its own and stays paused until you resume it (from the launcher's play key within a minute, from Music Assistant, or from the app). If the restart takes longer than about a minute, the TV drops out by rule (it stopped playing in the background more than 60 seconds earlier) and comes back only when you open CasaAmp.
6. Failure: the TV never reconnects even after opening the app (check the "This device" row), or the app crashes.

Force-stop and relaunch:

7. `adb shell am force-stop com.skullpluggery.casaamp.dev`, then open CasaAmp from the launcher.
8. Expected: the mini-player reads "Connecting…", then "This device", never another room first. The same player in Music Assistant comes back (same name, no second "This device" player, no new pairing), and the "This device" row shows the volume you set in step 10.
9. Failure: a duplicate player appears in Music Assistant (the TV's identity was not kept), or the volume is back at 100 (the level is not stored).

Sign-out while playing:

10. Play on this TV, then sign out in CasaAmp's Settings.
11. Expected: the music stops, the notification goes away, and the TV player goes unavailable in Music Assistant. No crash. The log shows `config off: signed out`.
12. Sign in again. Expected: "This device" connects again as in step 21, without a new pairing.

A reverse proxy that does not pass `/sendspin` (only if you reach Music Assistant through a reverse proxy):

13. Sign in through the proxy's address with the proxy set to not forward `/sendspin`.
14. Expected: the app works as a remote; the "This device" row shows "This device can't open its audio connection to the server. Check that the server's address passes /sendspin." after a few attempts. Because the TV has played before, Music Assistant may still list its player as unavailable: the row then shows this reason rather than a plain "Unavailable" (step 3.5).
15. Fix: forward `/sendspin` to Music Assistant as a WebSocket, the same way as `/ws`. Press OK on the row (or reopen the app): the speaker connects.

## 25. The soak: an hour in the background

1. Play a long playlist or album on this TV, press Home, and leave it for an hour without touching anything.
2. Expected: still playing after an hour, without drops, through every track change.
3. Failure: it stopped at some point. Note when the sound stopped; the log around that time says why (`pausing this TV: ...`, `service foreground=false`, `Sendspin.ConnectionSupervisor` lines).

## 26. Now playing: lyrics and the controls

1. Play a track with synced lyrics and open now playing (with the look Cover, then Vinyl). Expected: it rises over the page with the artwork at the left and, under the text and the controls, the lyrics filling the rest of the column; focus on Pause. Watch a few line changes: each new line glides to its place without a stutter.
2. Press Down until the lyrics have the ring, then OK. Expected: they open over the whole screen, the cover and the controls at the left, focus on Pause. Back: the player again, the lyrics in it have the focus; Back once more leaves now playing. Close them and let a track without lyrics and then one with lyrics play: they stay closed. Open them and do the same: they are open again with the second.
3. In the open lyrics press Right until the lines have the focus. Expected: a ring around one line. Up and Down move through the lines, OK goes to the line in the song. After 5 seconds without a key the lyrics follow the song again. Left goes to Pause, and Up to the clock between the times: OK opens it, Left and Right move the lyrics by half a second, up to 10 seconds each way, and the number tells by how much; a held key stops at 0. OK, Back or 5 seconds without a key close it with the ring still on the clock, which has a dot while the lyrics are moved.
4. From Pause press Up three times, then OK. Expected: the clock, the bar, then the handle at the top, and the lyrics go into the card.
5. Play a track with plain (unsynced) lyrics longer than the screen. Expected: Right from the buttons goes to them, and Up and Down scroll them.
6. Leave now playing alone while music plays. Expected: after 3 seconds, or the time chosen under Settings, Playback, "Hide buttons after", the controls fade in both the player and the open lyrics; the artwork, the title, the names, the quality and the lyrics stay where they are, also over the next track change. Nothing has a ring meanwhile, wherever the focus is. Any arrow: the controls are back with the focus where it was, and nothing else happens, also while it is held. With "Never" they stay.
7. Google Play's TV quality guideline TV-PC says: "While a video or audio is playing, pressing the D-pad center button pauses the media that is playing. When playback is paused, pressing the D-pad center button resumes playback. The D-pad left and right buttons fast-forward and rewind the current track, respectively." It makes no exception for hidden controls. With the controls gone, check: OK pauses and brings them back, and OK again resumes. Left and Right only bring them back, so they do not seek while the controls are hidden, which that guideline asks for as well; on the progress line they do. Play/pause, next, previous, fast forward and rewind on the remote act at once in either case and bring them back.
8. Pause, and wait a minute. Expected: the controls stay. Also with the list behind the arrow, the looks or a panel open.
9. Hold OK on any control of the player. Expected: the player shrinks to a card beside the other look; Left and Right move, OK chooses, Back leaves. Watch for dropped frames: both players are live.
10. With the lyrics closed go to the speaker's name and press Right. Expected: the ring is around the volume. Left and Right change it by 5 (a group by the server's steps, all its speakers with it), OK mutes, Up and Down go on. No volume pill shows. With this TV alone as the speaker there is no slider: the remote's volume keys are the TV's own.

## 27. Sound: what this TV asks for and plays

This is the first build that sends PCM through your speakers. A format mismatch would come out as full-scale noise, so keep the receiver low until step 3 says the sound is right.

1. **Before the first play, turn the receiver down to a low level.**
2. `adb shell am force-stop com.skullpluggery.casaamp.dev`, open CasaAmp, and as the first play after the start, play a FLAC album at 44.1 kHz on this TV.
3. Expected: clean music at the low level, starting within two seconds of pressing play, with no pause and no message. Then raise the receiver to your usual level.
4. Failure (noise, distortion, crackle, music at the wrong speed, or anything else wrong): **turn the receiver down first.** Then, in CasaAmp's Settings, under "This device", switch "Match this device's audio output" to Off, and write down what you heard. In a debug or perf build, also copy the `CasaAmp.Output` and `CasaAmp.Speaker` `request` lines from the log.
5. Expected in the log (debug and perf builds only, because release builds write no app log), in this order:
   - `CasaAmp.Output` `output 48000 Hz, 16 bit, fromDevice=true`
   - `CasaAmp.Speaker` `request PCM 16 bit`
   - `Sendspin.AudioPipeline` `Stream start: gen=1`
   - `Sendspin.AudioTrackSink` `AudioTrack opened: 48000Hz 2ch 16bit`
   - `Sendspin.AudioScheduler` `First audio: gen=1 setupMs=...`, with `setupMs` under 2000 and `lateDrops=0`
6. Failure: `setupMs` over 2000, `Correction late` or `Audio loop gap` lines in the first seconds, or a pause. Note the `clock=` value of the `First audio` line, and count the `concurrent copying GC` lines from the `art` tag in the same seconds.
7. In Music Assistant, open this TV's player and look at what it streams. Expected: PCM at 48 kHz and 16 bits for the 44.1 kHz track, so the server made the one resample. If the receiver shows the incoming format, it shows PCM 48 kHz.
8. Set CasaAmp's volume for this TV to 80, then back to 100. Expected: no click and no gap.
9. In CasaAmp's Settings, under "This device", switch "Match this device's audio output" to Off. Expected: a short break while the speaker reconnects, then the same track as FLAC, sounding the same. In the log: `request FLAC 24 bit` and `AudioTrack opened: 44100Hz 2ch 24bit`, the behavior from before this change. Switch it back On: another short break, then PCM again (`request PCM 16 bit`). The setting is kept after a restart of the app.
10. If a FLAC stream's decoder fails (matching Off): the music comes back at the same place within a few seconds with no message (log: `restarting this TV's stream: decoder failed`). A second failure within 30 seconds pauses the TV with "This device had trouble playing this stream. Paused."
11. If you prefer FLAC over the network at 48 kHz, Music Assistant can do it on its own. Switch the matching Off (step 9). Then, in Music Assistant's advanced settings for this TV's player, choose the preferred Sendspin format FLAC 48 kHz, or set the flow mode sample rate to 48000. The server then resamples to 48 kHz, and Android's mixer reduces the 24 bits to 16 itself, without dither. CasaAmp never changes these server settings.

## 28. Frame timing with the perf build

The perf build is the release build (R8, shrunk, the libraries' baseline profiles) signed with the debug key and with the app's logs. Like the debug build it is CasaAmp Dev, so it installs over a debug copy and keeps its sign-in and its speaker's identity, and it leaves a release copy alone. If CasaAmp Dev is not on the TV yet, sign it in after installing it. On the TV no script presses a key: you move through the app with the remote while `scripts/tv-frames.sh watch` only reads the frame statistics.

1. Build it: `./gradlew :android-app:assemblePerf`. Run the unit tests first; only a build whose tests pass goes on the TV.
2. Install it and compile it as Android does after its idle maintenance: `adb -s <tv serial> install -r android-app/build/outputs/apk/perf/android-app-perf.apk`, then `adb -s <tv serial> shell cmd package compile -m speed-profile -f com.skullpluggery.casaamp.dev`. Never uninstall or clear the app's data: that signs it out and orphans its speaker.
3. For each leg below, the computer runs `sh scripts/tv-frames.sh watch <tv serial> <seconds> <label> | tee -a tv-frames.txt` and says "go"; you do the leg with the remote until the seconds are up:
   - `home-pages` (20 s): Home at its top, focus on the hero's button, going through its pages with Right and back with Left.
   - `home-moving` (20 s): Home, moving left and right along shelves and down and up between them.
   - `open-album` (10 s): opening an album from a shelf and waiting until its page has its artwork and tracks.
   - `library` (15 s): Library from the top bar, moving through the grid.
   - `np-rest` (15 s): now playing with something playing, no key pressed.
   - `np-controls` (10 s): moving between the controls without pressing OK.
   - `panel` (10 s): the queue or speakers panel open, moving through its list.
   - `lyrics` (20 s): now playing with lyrics on a track that has synced lyrics, no key pressed.
4. Expected: in the legs with continuous movement (Home, Library, a panel), few janky frames and a `p50` under 17 ms; `gpu-p50` is the graphics chip's share of a frame. The release build measured before plan 5's graphics work had 66% janky frames, a median of 29 ms and a 90th percentile of 61 ms. The rest legs draw a few frames a second; read their janky count, not their median. Keep `tv-frames.txt`.

Notes:
- Never send scripted keys to a real TV: a key can land on a play button and start music. The route mode runs only on the emulator (it checks the screen before every OK and Back), and on a TV the script only watches.

## 29. Quality and the audio path

Use the perf or debug build with this TV as the speaker, with now playing in the look Cover and then Vinyl.

1. Play a lossless album at 44.1 kHz on this TV and open now playing. Expected at rest, under the title: a silver `LOSSLESS` badge, "FLAC · 48 kHz" and the source's icon after it (the rate this TV's output runs at; a bit depth only if the output reports one), never a gold `HI-RES` while Android's mixer plays it. The compact player in the top bar shows the same badge. Nothing on the screen moves while the music is paused.
2. Press Up until the quality line is focused, then OK. Expected: the audio path panel opens as a page of cards, all of it read with Down and Up; the card in focus is whole and clear of the edges. First the track's cover, title and artist. The first card, "Output", has now playing's badge beside its title (none for a lossy path), five stars, filled as far as the rating goes (half stars too: Bit-perfect 5, Excellent 3.5 to 4, Good 2.5 to 3, Fair 1.5 to 2, Poor 0.5 to 1) and dimmed beyond it, what is heard in a few large words ("Bit-perfect", "Lossless", "Lossless, adjusted", "Lossless, converted", "Lossy source", "Lossy stream", "Lossy over Bluetooth"), one sentence naming the step that decides it, and the format that is heard. When Music Assistant says too little there are no stars and it reads "Lossless source" or "Not enough information". From your seat you can tell a filled star from a half and a dimmed one. For any verdict but Bit-perfect a "Changes" card comes next, one short line per change ("96 → 48 kHz", "Normalization"), the most significant first, each ending in the stars it takes off: the first in full ("−2★"; 1 for a level change such as "Normalization", 2 for a reshaped sound such as "96 → 48 kHz" or "DSP", 3 for lossy, 4 for low bit rate lossy), the next two half a star each ("−½★"), any further one nothing and dimmed. The costs add up to the stars missing above. On this TV "Timing adjusted for sync" is the last change while its player alters samples to stay in time: always soon after the start in a group; alone for a few seconds after a gap or a change of format, and for a few minutes after hours of music without a pause. As the only change it takes off 1 star, and beside any other it takes off nothing. Without any change this TV has all 5 stars and reads "Bit-perfect", as any other speaker does. What happens at this device's output starts with "Output". Then one card for each step: Source, Music Assistant and Delivery (and Decoder, only if it decodes to another format than was delivered), each with its facts in columns, a small label over each value; Source has the badge of the original and Delivery that of what is sent. Only what Music Assistant tells is there: a source may have a loudness, a size and a length. After the format, the Output card at the top has up to five facts: "Device" (the name Android reports for the receiver; left out when Android reports none, only this box's own model, or only the word HDMI), "Connection" ("HDMI", or "HDMI ARC" or "HDMI eARC"), "Running at" ("48 kHz", with a bit depth after it only if the output reports one) and "Supports" (the highest rate and bit depth the receiver tells Android it takes; left out when it tells none), and "Volume" (the app's, and on an output other than HDMI or Bluetooth the device's own as well). Write the first four down: only the real receiver shows them. Below Android 13 only "Running at" can appear. Delivery says "Via" and how Music Assistant reaches the speaker ("Sendspin" for this TV) when the server names it. A change with a small arrow can be fixed from here and takes focus by itself; the others are plain text. The last row, "Audio settings", opens Settings on "Match this device's audio output"; it is there only on this TV, and not while a change already opens that setting (step 15). Press Down to the end and Up to the top, then Back: focus returns to the quality line.
3. With "Match this device's audio output" On (step 27): the Delivery stage shows PCM 48 kHz 16-bit; the verdict is Good, with the change "44.1 → 48 kHz" (and "24 → 16-bit" if the source was 24-bit). Switch it Off: the Delivery stage shows FLAC at the album's rate; the verdict stays Good, now with "Output 44.1 → 48 kHz".
4. Lower this TV's volume from Music Assistant with the panel open. Expected: "Volume 80%" (with the real level) is among the changes while it is under 100%, and follows. It takes off 1 star as the only change (beside it, "Timing adjusted for sync" takes off nothing), half a star as the second or third, and nothing after that.
5. In Music Assistant switch volume normalization on for this player's queue and play the next track. Expected: "Normalization" is among the changes, and the Music Assistant stage says which kind and its gain when the server gives one.
6. Pick another speaker that plays the same album. Expected: the Delivery stage says how the speaker is reached ("Via AirPlay", for example), the Output card at the top ends with the speaker's name, no change starts with "Output", and there is no "Audio settings" row.
7. Play a hi-res album (24-bit or 96 kHz) to another speaker that takes it as is. Expected: a gold `HI-RES` badge. On this TV the same album shows `LOSSLESS` unless the Output card reports more than 16 bits or more than 48 kHz.
8. Open an album, a playlist, an artist page, search results, Library and the queue. Expected: every track, and every album card, whose original is hi-res or lossless has a small gold or silver badge without a word, with focus or without; a lossy one has none, and no row or card tells a bit rate, a format or the quality's source. From your seat you can tell gold from silver. The badge says what the source is; only the queue's playing row says what comes out, as now playing does. A playlist's Spotify track that the library also has as a better file gets that file's badge, a moment after the list comes to rest: only what is on the screen is looked up. Nothing moves when a badge comes; a long title is only cut shorter.
9. Open an album from "Recently added albums" and one from the Albums grid. Expected: under its details, the album's badge, short format and source icon. An album that lists no format for one of its sources gets its tracks' lowest when that is better than what it lists, a moment later and without anything else moving; one whose tracks have none either shows nothing. Its card in a list has the same badge.

Fixing a change from the panel. These steps write settings in Music Assistant for the speaker the menu names; note what each was before, and put it back in Music Assistant afterwards if you want it back (the panel only turns things off).

10. With volume normalization on for this player's queue, open the panel, focus "Normalization" and press OK. Expected: a menu with one line, "Turn off normalization for" and the speaker's name. Back closes it and nothing changed. Open it again and press OK: the music stops for about a second and goes on from the same place, "Normalization" leaves the list by itself, and the stars it took off come back unless another change takes its place. In Music Assistant the queue's own volume normalization now says disabled; the default for all queues is unchanged.
11. With a DSP on for this player, the same for "DSP". Expected: the music restarts where it was. In Music Assistant the DSP of this player is off and its filters and gains are all still there. On 2.10 the name of a chosen preset is no longer shown; on 2.11 it stays.
12. With crossfade on, the same for "Crossfade". Expected: "Off from the next track.", the music goes on undisturbed, and the change is gone once the next track plays.
13. In a group, choose a speaker that plays along with another. Expected: normalization and crossfade name the group's leader, whose queue plays; DSP names the chosen speaker.
14. Play an audiobook or podcast episode at another speed. Expected: "Speed" with "Set speed to 1× for" the speaker; it goes back to normal speed from the same place. With ambient sound on, "Turn off ambient sound for" the speaker stops only that sound.
15. Switch "Match this device's audio output" Off (step 27) on an output that reports 16-bit. Expected: the change that starts with "Output" opens a menu with "Open This device settings", which opens Settings with that row focused. Switched On again, the conversion moves to Music Assistant (step 3): the stars stay the same. With the setting already On that change is plain text.
16. "Volume" and "Muted" never open a menu: the panel does not make anything louder.
17. Sign in as a user who is not an admin and press OK on "Normalization" or "DSP". Expected: no menu, but "This setting is in Music Assistant, and this account can't change it."; crossfade and speed still work.

## 30. Finding servers on the network

Use the debug or perf build. The emulator sees announcements only from some networks, so this is checked here.

1. Sign out (Settings, Account, "Sign out", OK twice). Expected on the Connect screen: the refresh button at the right of the address field and "Looking for servers…" under it, and within a few seconds your server in a list under the field: its name on the first line, and on the second its address in full ("http://<its address>:<port>") with its Music Assistant version beside it. The scan ends after about five seconds; the refresh icon then stops turning and nothing on the screen moves while focus rests on the refresh button.
2. Press Right from the address field. Expected: focus moves to the refresh button; Left brings it back to the field.
3. Press Down from the address field to your server's row, then OK. Expected: the field holds that address and focus moves to Username. Nothing connects by itself.
4. Sign in with that address. Expected: it works as with a typed address.
5. Sign out again, go to the refresh button and press OK. Expected: "Looking for servers…" while the icon turns; your server stays listed during the scan.
6. Type an address over the field (for example your server's public name). Expected: the typed text stays; a scan never replaces it, only picking a row does.
7. Signed in, open Settings, Account, "Server address", OK. Expected: the field opens with the current address, a scan starts, and only the server you are signed in to can be listed (a found server with another id is left out, because the stored sign-in works only there). Picking it puts its address in the field and returns focus to the field; confirming with the keyboard's Done checks and switches as before.
8. Connect this TV to another network (or a guest network that hides other devices) and open the Connect screen. Expected: after the scan, "No servers found on this network. Type the address instead.", and typing an address still works.

## 31. Sign in from another device

You need a phone, tablet or computer with a camera or a browser, on the same Wi-Fi as the TV.

1. Sign out (Settings, Account, "Sign out", OK twice). On the Connect screen, pick your server from the list or type its address. Expected: within about a second "Sign in from another device": on the left an address ("http://<the TV's address>:<port>") and a code of eight characters, on the right a QR code, and "Sign in with a password" under both, with the focus. Nothing on the screen moves while you wait.
2. Scan the code with the other device's camera (or type the address into its browser, and the code into the page that opens; try a wrong code first: "That code isn't right. Check it in CasaAmp."). Expected: a page "Sign in to CasaAmp" with your server's name and address, a username and a password field. A password manager offers to fill them.
3. Reload the page three times. Expected: it opens each time and the TV keeps showing the same code (not "This code has expired.").
4. Sign in on that page with your Music Assistant account. Expected: the page says "Signed in. Go back to CasaAmp."; the TV shows "Signing in…" and then Home, signed in as your user. The code on the TV is gone.
5. In Music Assistant's own web interface, open your user's list of sessions (tokens). Expected: a new one named "CasaAmp on <this TV's model>".
6. Sign out again and show a code. On the other device, open the page and enter a wrong password. Expected: "Wrong username or password." on the page; the TV keeps waiting with the same code.
7. Leave the code alone for ten minutes. Expected: "This code has expired." and a "Show a new code" button on the TV; the old page, if you submit it, says "This code has expired. Show a new one in CasaAmp." Press "Show a new code": a new code appears and the old address no longer opens anything.
8. With a code showing, press Home on the remote, then come back to CasaAmp. Expected: the old address no longer opens; a new code is shown.
9. Turn Wi-Fi off on the phone (mobile data only) and open the address. Expected: the browser cannot open the page at all. If the page was already open, signing in says "This device can't reach <your server's address>. It has to be on the same network as CasaAmp."
10. If the TV uses a VPN, or is on a network that is neither Wi-Fi nor Ethernet: expected, no code is shown at all, and typed sign-in still works.

(Skip 11 to 13 for now: signing in with Home Assistant is switched off by `HOME_ASSISTANT_SIGN_IN` in `core/session/SignInOffer.kt`. Expected instead: no screen and no page offers it.)

11. If your Music Assistant is connected to Home Assistant: open the page of the QR code on your phone. Expected: "Sign in with Home Assistant" under the form. Press it. Expected: Home Assistant's own sign-in page, then "You can go back to CasaAmp now.", and the TV is signed in as the Music Assistant user of that Home Assistant account. **Failure to look for: a page that does not open after the Home Assistant sign-in. The phone must reach Music Assistant at its base URL (or its External URL, if CasaAmp uses that one), not only at the address typed here.**
12. Do the same on a phone or tablet: type the address on the sign-in screen and press "Sign in with Home Assistant". Expected: the browser opens over CasaAmp and closes by itself after the sign-in. Take two minutes over the password once: it still comes back by itself. After more than three minutes the last page may stay; close it, and CasaAmp is signed in.
13. While that browser is open go back to CasaAmp and press Cancel, then finish the sign-in in the browser. Expected: CasaAmp stays signed out. In Music Assistant's settings, under your sessions, remove the unused "OAuth (homeassistant)".
14. (Skip this one for now: approval is switched off until a stable release of the server has it, by `APPROVAL_FROM_ANOTHER_DEVICE` in `core/session/SignInOffer.kt`.) Expected: "Approve from another device" on the sign-in screen instead of the QR page. Press it, scan the code with a phone that is signed in to Music Assistant's web app and approve. Expected: the TV is signed in as that person within a few seconds. Refuse one, cancel one and let one run out: each says so, and nobody is signed in.

## 32. Going to an album or an artist

Use the debug or perf build.

1. Play a track from the library and open now playing. In Cover, with the lyrics closed, press Up from the play button: the speaker, the progress bar, the quality line, then the names under the title. Expected: the names look like plain text until one has focus, then it has the focus ring; Right goes to the album's name and Left back. Right from the album goes on to the heart, Down goes back to the quality line.
2. Press OK on the artist. Expected: the artist's page, with focus on Play and the page in the artist's own colors. Back returns to now playing. The same for the album.
3. From such a page open now playing with the compact player, then press Back twice. Expected: the page, then the screen from before now playing, not now playing again.
4. Play a radio station, and something from outside Music Assistant's queue. Expected: Up never stops on a name.
5. In Library, Tracks, press Right on a track, then close it with Back and hold OK on it. Expected both times: a menu with names under the row, "Play next", "Add to queue", "Go to album", "Go to artist", "Go to track", "Endless mix", "Like", "Add to playlist". No direction leaves it; Back closes it, with focus on the row. Go to the album, press Back: focus is on the same track with its menu closed. On an album's page the tracks offer no "Go to album"; on an artist's page no "Go to artist" for that artist.
6. On an album's page press Up from Play. Expected: the artist's name under the title takes focus and OK opens the artist.
7. Open the queue and press Right on an upcoming track. Expected: a menu with what can be done from its place (play next, move up, move down, remove), then the album and the artist. After moving a track focus is on it, after removing one on the next. Choosing a page closes the queue and opens the page; Back returns to now playing.

## 33. Listening stats

Needs Music Assistant 2.11 or newer and a few finished tracks: the server counts a track once about 90% of it has played, and only since its upgrade to 2.11.

1. Look at the top bar with something queued, then with no speaker chosen. Expected: one bar with Home, Search, Library and Stats, each an icon alone that you can tell apart from your seat, and a light pill behind the current one that slides to the next when you choose it; the compact player and the destinations are one dark bar in the colors of the music, without a line or another color between them; nothing overlaps and "No speaker" is not cut.
2. Press OK on Stats, then Down. Expected: focus on the selected period ("Last 30 days" the first time). Under it: plays, busiest day and "Counting since", the bars with a date at each end, and the start of "Top tracks". The colors are the playing track's and there is no large artwork.
3. Move along the periods. Expected: nothing changes until OK; then the page loads that period with focus still on it. "Last 12 months" and "All time" show months and no busiest day.
4. Press Down through "Top tracks", "Top artists by listening time" and "Top albums". Expected: each shelf shows whole, and with the last one "Your library" shows under it. Artist names appear on the tracks within a moment. Press Up back to the periods: the numbers and the bars are in view again.
5. Press OK on an artist, then Back; the same for an album. Expected: its page opens; Back returns to the same card. OK on a track plays it. An item marked "No longer available" does nothing.
6. Compare the plays and the top lists with the Statistics page in Music Assistant's own web interface, for the same user and period. Expected: the same numbers.
7. Choose "All time", leave the app and open it again. Expected: Stats opens on "All time". Switch to another account: it has its own period and its own numbers.
8. With Stats open, turn the network off, choose a period not opened yet, wait for "Couldn't load your listening stats.", then turn it on. Expected: the period loads by itself after "Reconnecting…" goes; Retry works too.
9. On a server older than 2.11, if you have one: expected, no Stats in the top bar, and Left and Right pass from Library to the speaker.

## 34. Orders, shuffle play, endless mix, recent searches and the sleep timer

Sign in with an account that has a filled library; a second account helps for step 6.

1. Library, Albums: press OK on the tab. Expected: focus goes into the list. From the right half of the first row press Up. Expected: focus is on a small chip at the right end of the tabs that says the order ("A to Z") with a caret. Press OK: a menu with six choices opens over the page, all of them whole and readable from your seat, the current one checked and with focus; nothing under it moves. Choose "Newest release". Expected: the menu closes, focus is on the chip, the old covers dim, then the list starts at its top with the newest year. Open the menu again and press Back: it closes and nothing changes.
2. Try every order of every tab once. Expected: a list each time, never "Couldn't load your library." Write down any order that takes more than about 2 seconds. "Most played" and "Recently played" count what everyone on the server played. In "By artist", see that no album is missing: the server leaves out one without an artist.
3. From the chip press Left. Expected: the selected tab, unchanged. In Tracks press Up from the first row. Expected: the chip, with the tabs one Left away. Going Right past the last tab also reaches the chip, and it then sorts Radio, the list that shows.
4. Open an artist from a music service. Expected: "Popular", "Albums", "EPs" and "Singles" each have a chip with their own order at the right end of the title, where Down and Up pass; changing one leaves the others. In Albums choose "Most popular". Expected: releases with more of the tracks under "Popular" come first, then the newest. Open an artist only in local files: "Most popular" is not offered.
5. Close the app and open it again. Expected: every order is as you left it, and Library opens on the tab used last.
6. Switch to another account. Expected: its own orders, tab, recent searches and chosen speaker (the defaults when new). Switch back: yours are still there. Sign that other account out and in again: it has the defaults.
7. On an album, an artist and a playlist press "Shuffle". Expected: the music starts at a random track and shuffle is on in now playing. Then press "Play" on an album: it plays in order with shuffle off. "Play" on an artist or playlist after "Shuffle" stays shuffled: the server keeps the queue's shuffle.
8. Look at the buttons of a page. Expected: Play, Shuffle, the heart and three dots on one line, nothing cut off. OK on the dots opens a menu with Play next, Add to queue and Endless mix (not for a playlist); Back returns to the dots. An audiobook or podcast has no Shuffle.
9. Press "Endless mix" on an artist, on an album, and on a track (Right on its row; on a page behind the three dots). Expected: within about 10 seconds a mix of that music and similar music, and new tracks keep coming near the end of the queue. Now playing has no shuffle and repeat buttons meanwhile. Try a track that is only in local files too: without a music service that knows similar tracks the mix can be poor or fail.
10. In Search type a word, wait for the results, clear it without opening anything. Expected: no recent search. Type it again, open a result, press Back and clear the field: it is under "Recent searches". Down from the field goes to the latest one; OK runs it, with focus on the field. "Clear" empties the list.
11. In now playing open the list behind the arrow, go to "Sleep timer off" and press OK a few times. Expected: "Stops in 15 min", 30, 45, 60, then "Stops after this track" (from 2.11, and not for radio), then "Sleep timer off". The list stays open meanwhile and names the state.
12. Set 15 minutes and leave the app with Home. Expected: the music stops after 15 minutes, on this TV and, in a second run, on another speaker. With "Stops after this track" it stops when the track ends and does not start the next one.

## 35. Settings

1. Open Settings and press Down through the categories without OK. Expected: the rows on the right change with the category, and each category's second line says what it is set to. From your seat you can read those lines and tell a switch that is on from one that is off.
2. Under Playback, press Right, switch "Show lyrics" Off with OK. Expected: the switch slides, and Playback's line changes to "Lyrics off". Switch it back On.
3. Under Appearance, Look has five rows: Colors, Home, Now playing, Lyrics and Library. Press OK on Colors, Home and Library. Expected: nothing opens, as each has one choice. OK on Now playing. Expected: Cover and Vinyl in a list, the current one checked; choosing the other moves the check mark and the line under Appearance ("Dynamic · Vinyl player") at once, and now playing shows it, while Home and Library stay as they were.
4. Under Appearance, switch "Reduce effects" On, then switch another setting. Expected: the switch jumps instead of sliding, and Appearance's line ends in "Effects reduced". With the look Vinyl, open now playing: the record stands still while music plays with the tonearm on it, and on pause the arm is on its rest at once. Switch it back Off.
5. Under Account, press Down to the last row. Expected: the list scrolls to "Sign out", which stands apart. OK once: "Sign out?" with "Press again to sign out, or Back to stay signed in." Back: it is "Sign out" again. Back again: focus is on Account. With a second account stored, "Remove account" is above it and lists only the accounts not in use; it asks the same way, and "Switch account" offers no removal.
6. Open "Switch account" and press Back. Expected: focus is on "Switch account".
7. With two accounts on two servers, stop the other server (or take it off the network), then choose its account under "Switch account". Expected: "Signing in…" for up to ten seconds, then the reason, with "Signing in…" moving to the account you came from until it is back (ten seconds at most); Back leads to Settings. Now playing and the speakers work again.

## 36. Voice search and the search key

Only the decisions behind these steps are tested (which key does what, no recognizer, a refused or canceled one, what counts as heard, what the field shows meanwhile). The emulator has no working speech recognizer, so listening itself, focus around it and the remote's keys have never been seen working.

1. Keep `adb logcat -s CasaAmp.Voice` running (a debug or perf build; release builds log nothing). A search that works reads `start`, `ready`, `speech began`, `partial 1`…, `final`, `end: heard`; a failed one names its `error:` or says `no answer`. The words themselves are never logged. Ask the TV whether it has a recognizer: `adb shell cmd package query-services -a android.speech.RecognitionService`, and `adb shell cmd package resolve-activity -a android.speech.action.RECOGNIZE_SPEECH` for the fallback, the system's own listening screen. If neither finds one, expect no microphone button in steps 2 to 7, and nothing else changed.
2. Open Search and press Down, then Right. Expected: focus goes from the field to a microphone button. Press OK. Expected, the first time only: the system asks whether CasaAmp may record audio. Refuse: a short message, and the button asks again at the next press. Allow, and say an artist. Expected: no other screen opens, the button changes while it listens and the empty field says "Listening…", the words come into the field as you speak, then their results. Clear the field: the search is under "Recent searches".
3. Press the microphone again and press Back while it listens; then press it twice; then once more and say nothing. Expected: each time it stops listening (by itself within about ten seconds the last time) and Search is as it was, with focus on the microphone, and no error or crash.
4. Do step 2 while music plays on this TV. Expected: the music pauses while it listens and comes back by itself.
5. With text in the field go Right to its last button and press OK. Expected: the field is empty and has focus. From the right end of a row of results press Up: focus goes to the field, not to a button.
6. In the top bar press OK on Search twice. Expected: the second press puts focus in the field; a third opens the keyboard. The keyboard has its own microphone key: try it too.
7. Settings, This device, Speaker name, OK, then Right to the microphone: say a name. Expected: it fills the field and nothing is renamed yet. The check mark beside the field saves it and stops music on this speaker. Back instead leaves the old name, and the row says what was not saved; OK opens it again, and Back once more drops it.
8. The remote's microphone or Assistant button: expected, the system's assistant opens and CasaAmp sees nothing; no app can change that. A remote or keyboard with a search key (or `adb shell input keyevent KEYCODE_SEARCH`): expected, Search opens and listens, from Home, an album, now playing and with the queue open. Without a recognizer, Search opens with focus in the field.
9. `adb shell am start -a android.intent.action.SEARCH -n com.skullpluggery.casaamp.dev/com.skullpluggery.casaamp.MainActivity --es query "quill"`, with the app open and again after a force-stop. Expected: Search opens with the word and its results, and nothing plays. Then Home, and open CasaAmp from the recent apps: the search does not run again.
10. Tell the assistant "search for" an artist "in CasaAmp", and "play" an artist "on CasaAmp". Write down what happens. The first may open CasaAmp's search, or the assistant may keep it to itself; the second is not supported and must not start anything in CasaAmp.
11. In the TV's Developer options turn on "Don't keep activities", which makes the system throw CasaAmp's screen away under another app's. Clear CasaAmp's microphone permission in the TV's settings and do step 2 again. Expected: after the permission question CasaAmp is on Search and listens. Turn the option off again.

## 37. Home rows, Autoplay, likes, playlists, genres and jumping to a letter

None of this has been seen on a screen yet: it was built with tests and previews only. Steps marked (2.11) show nothing on an older server, and no error either.

1. In Music Assistant's web UI open Discover, edit it, hide one row, turn on one that is off and move one to the top. Open Home here. Expected: the same rows in the same order (the web's players and top picks are not rows here). From 2.11 Home follows a change while it is open; before, at the next start. Then, at the end of Home, OK on "Customize Home". OK on a row, Down twice, OK. Expected: it moves two places, and Home and Discover in the web UI follow. Back while a row is picked up puts it back. Right opens its actions: rename it and hide another; the web UI keeps its own names. "Reset" brings back the server's rows. Another account that never edited Discover: Home as it always was. Back on Home, hold OK on a card, OK on "Edit this row". Expected: "Hide from Home", "Rename" and "Edit Home rows"; "Rename" opens right on that row's name, "Hide from Home" takes the row away at once. On a title with an arrow, Up from its cards, a held OK offers the same three.
2. Play an album and open the queue. Go to its end. Expected: a row "Autoplay when queue ends" with the switch Settings uses, after the last track you picked. (2.11) Near the end of the album tracks appear under that row: switch it off and they go; on, and new ones come within about 10 seconds. While the queue repeats, and in an endless mix, the row is not there.
3. Do step 2 for a speaker that plays along in a group. Expected: the same row and state as in its leader's queue.
4. In the queue press Save. Expected: "Saving the queue as a playlist…", and a playlist "Queue · " with the date and time under Library, Playlists after going away from the tab and starting the app again. Press Clear once: Save gives way to "Press again to clear", and nothing is cut off.
5. Open an artist from a music service and scroll to the end. Expected: the page is as quick as before; "Similar artists" comes a moment later when a service knows any, and (2.11) "Appears on" with compilations and guest albums, none of which is already in a shelf above. OK opens the card, Back returns to it. An artist only in local files may have neither.
6. (2.11) Library, a large Albums tab, order "A to Z". Expected: a faint column of letters right of the cards, dots between them where not all fit, those without music dimmer. Press Right from the last card of a row. Expected: the letters brighten and the current one shows large beside them. Hold Down to R. Expected: the letters without music are passed over and the list follows; where it was not loaded it dims for a moment. Press OK or Left. Expected: focus is on the first album at R. Hold Up: it goes on into Q and P without a jump, a gap or a card changing its column. Hold Down: S follows. Back: the real top of the list. On Tracks, where Right opens a track's menu, get to the letters by Up to the order and Right; Up from the first letter leads back to the order. Check a name that starts with a digit under "#", that no letters show for "By artist" or on Playlists, and whether the letters can be read from the couch and none is cut off at the screen's edge.
7. In now playing press the heart. Expected: it fills, and the web UI shows the track as liked. Take it back there: the heart empties here within a second. Turn this device's network off, change a like there, turn it on again: the heart is right within a few seconds. Next track: the heart is right for it. The library keeps a track whose like was taken back.
8. Like an album from a service that is not in your library. Expected: "Liked and added to your library", and it is there. Say whether the service's own app shows the like too. **On 2.10, with Apple Music or Plex: press a filled heart. Expected: it stays, with "That would be a dislike in Apple Music. You can still do it in Music Assistant.", as that server sends a dislike there. From 2.11 it empties and the service shows no rating.** Then press an empty heart twice quickly: it ends empty.
9. Likes are each account's own from 2.11, and one set for the whole server before. With two accounts, check which you have.
10. In Library press the heart beside the order. Expected: only what is liked, in the same order, and "No liked items here." for a tab without any. Artists here include those without an album in the library.
11. On a track's row press Right and choose "Add to playlist"; do the same in now playing, in both looks. Expected: your playlists, the last played first, scrolling when there are many; OK says "Adding to" and the playlist's name, and focus is where it was. The controls stay while the list is open. Add the same track again: the same words, but the playlist keeps it once. From a card's menu (hold OK) press "Add to playlist" twice quickly: the list opens and nothing is picked.
12. In now playing, in both looks, open the list behind the arrow. Expected: all of it on the screen, none cut off; focus stays in it until Back, which returns to the arrow. The audio path also opens from the quality line.
13. Hold OK on a card on Home, in Search, Library and on an artist's page. Expected: after about half a second a menu under the card; letting go does nothing. Down and OK runs the choice. Then a short press on the same card opens or plays it at once, the first time. Keep OK held for three seconds: still only the menu.
14. Open Speakers. Expected: a speaker with something to play has Play or Pause in its row, and each one that is available an arrow; the level shows once the row is open. Right goes from the row to Play, then to the arrow, and Left back; OK on the arrow opens the row, with focus on the volume. Then group two speakers. Expected: "Group volume" under "Play together", at the level of the louder one. **Start low.** Up and down move both by Music Assistant's own small step and keep the balance; hold a button: it runs smoothly and does not jump back. Turn the louder one well down in its own row and press + on Group volume at once: it goes up one step from there, never back toward the old level. Take the speaker out: the row goes, and focus is on a speaker.
15. Library, Genres. Expected: names on tiles, and all six tabs, the heart and the order fit on one line on every tab. OK opens a page with Play and shelves of what the genre holds; Play plays the genre. Write down whether the list is useful: it is as good as the tags and services behind it.
16. With a guest account, press the heart, "Add to playlist" and Save. Expected: "This account can't change the library." each time, and nothing changes.

## 38. Home's hero and the compact player

1. Open the app with something paused on the chosen speaker. Expected: Home, with the track's artwork behind the top of the screen, focus on the button under its title, dots at the other end of its line, and a bar at the top with the four destinations alone. The first shelf stands whole under the hero.
2. Press OK. Expected: the button answers at once, and the music plays.
3. Press Right five times, slowly, then hold Left. Expected: one page after the other, each an item of a shelf under that shelf's name; the artwork moves less than the words, and nothing stutters. On every page but the first the bar opens for the compact player, smoothly, and closes again on the first. The colors follow within a second.
4. On an album's page of the hero press Up, then OK. Expected: a ring around the words, then the album's page. Back: focus is on the hero's button, on the same page of the hero. On the first page the same opens now playing.
5. Press OK on the button of a suggestion. Expected: it says "Starting…" at once and the music starts; the hero goes to its first page, which shows it.
6. Press Down from the button. Expected: the first shelf at the top, the hero gone, the compact player there. Up again: the hero, with focus on its button. Up twice more: the words, then the bar's Home.
7. From the bar's Home press Left with the compact player there (from Search, for instance). Expected: focus on the compact player, where the button for the next song now shows; OK opens now playing, which grows out of it, and Back lets it shrink back. Right from it goes to its play button, to Next, then to Home, and both buttons do what they say.
8. Turn on "Reduce effects" and turn the pages. Expected: they fade in place.

## 39. Local network access

Only on a television with Android 17 (API 37) or newer, and only with a build that targets 37 (`-Pcasaamp.targetSdk=37`). No emulator image of a television has Android 17 yet: this was tried on Android 16 with its test switch, so the system's own question may look different.

1. Install over a signed-in copy that targets 36 and open the app. Expected: after about two seconds "Local network access" in a sheet at the bottom with focus on Continue, and the notice at the top.
2. Press Continue and allow. Expected: Android asks about nearby devices, then Home loads by itself.
3. In Android's settings take the permission away again and open the app. Press Continue and refuse. Expected: no second question. Up from the bar leads to the notice, and OK on it opens the app's page in Android's settings. Allow it under Permissions, Nearby devices, and press Back: Home loads.
4. Sign out, refuse, and enter a local address. Expected: "CasaAmp needs local network access to reach this address." at once, not after ten seconds. "Allow access" is right under the address. Allow it: the code for signing in from another device appears beside the form, and a phone on the same network can open its page.
5. With access refused, sign in over Tailscale by its 100.x address, by its `.ts.net` name, and by a name of your own that leads there. Expected: all three work, artwork and this device as a speaker too, and nothing asks.
6. With access allowed, play on this device, press Home and wait ten minutes. Expected: the music goes on. In Settings, About, Diagnostics "Local network access" says "Granted".

## 40. Wrap up

1. With music still playing, collect the second set of snapshots:
   - `adb shell dumpsys activity services com.skullpluggery.casaamp.dev > dump-2-services.txt`
   - `adb shell dumpsys media_session > dump-2-media-session.txt`
   - `adb shell dumpsys audio > dump-2-audio.txt`
   - `adb shell dumpsys media.audio_flinger > dump-2-audio-flinger.txt`
2. Take a bug report: `adb bugreport casaamp-bugreport.zip` (it takes a few minutes).
3. Stop the log capture with Ctrl+C.
4. Keep `casaamp-session.log`, the `dump-*.txt` files, the bug report and your notes with the times together, on your own machine. They can contain the server's address: do not share them as they are.
5. A note for later: clearing CasaAmp's data or uninstalling it gives the TV a new identity next time, and the old player stays in Music Assistant as an orphan. Delete it there in the player settings.
