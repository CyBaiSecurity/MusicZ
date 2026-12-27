# MusicZ 🎵

A music player for Android that learns what you like. Your songs are saved on your phone, so they play without internet. No ads and no account.

<p>
  <img src="docs/home.jpg" width="250" alt="Home screen with moods and speed dial">
  <img src="docs/player.jpg" width="250" alt="Player screen">
  <img src="docs/queue.jpg" width="250" alt="Queue of songs playing next">
</p>

## What's new in 2.3
- Added songs get their title, artist, album and cover saved inside the file, for other players too
- Share a song from YouTube or YouTube Music to MusicZ to add it
- Covers inside your own song files are shown, without internet
- Updates 2.2 in place

## What's new in 2.2
- Installs beside MusicZ 1.0, 2.0 and 2.1, under the name MusicZ 2, so nothing has to be uninstalled
- Add songs that are already on the phone, without downloading them again
- Works on Android 7 and newer

## What's new in 2.1
- New Home, player and Up next screens in the colours of each cover
- A one-tap mix for the time of day, and related songs in the player
- Steer autoplay towards similar, calmer or more upbeat songs
- Save the queue as a playlist
- Even volume, with a switch in Settings

## What's new in 2.0

- **Home picks songs for you**, based on what you play, like and skip.
- **Moods:** tap Relax, Workout, Party and more to hear songs that fit.
- **Search** finds songs, artists and playlists as you type.
- **Music keeps going.** When your list ends, similar songs follow. You can also start a radio from any song.
- **Your queue is still there** when you come back. Drag songs to reorder them, and undo if you remove one by mistake.
- **Sleep timer, likes and sorting**, plus you can fix a song's title and artist.

## Install it on your phone

You need Android 7 or newer, and a computer with [Android Studio](https://developer.android.com/studio).

1. On your phone, turn on **USB debugging**, then connect it to the computer.
2. In Android Studio, open the `App` folder of this project.
3. Choose your phone at the top and press **Run ▶**.

## Use it

1. Open **Library**, tap **+**, paste a song link and tap **Add**, or share a song to MusicZ from YouTube. This step needs internet.
2. Play a few songs and like the ones you enjoy. Home gets better as you listen.

If adding a song says the site is blocking requests, wait a while and try again.

## For developers

Run `./check.sh` to test and build. [AGENTS.md](AGENTS.md) explains how the code is organised.

MusicZ is free to use under the [MIT License](LICENSE).
