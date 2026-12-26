# MusicZ 🎵

A music player for Android that learns what you like. Your songs are saved on your phone, so they play without internet. No ads and no account.

<p>
  <img src="docs/home.jpg" width="250" alt="Home screen with moods and speed dial">
  <img src="docs/player.jpg" width="250" alt="Player screen">
  <img src="docs/queue.jpg" width="250" alt="Queue of songs playing next">
</p>

## What's new in 2.0

- **Home picks songs for you**, based on what you play, like and skip. Many picks tell you why they are there.
- **Moods:** tap Relax, Workout, Party, Focus and more to hear songs that fit. You can correct a song's moods.
- **Music keeps going.** When your list ends, similar songs follow. You can also start a radio from any song.
- **New player:** drag songs to reorder what plays next, set a sleep timer, or swipe to change songs.
- **Likes, search and sorting** make songs quicker to find. You can also fix a song's title and artist.
- **Your songs and playlists stay safe** when you update from 1.0.

## Install it on your phone

You need Android 8 or newer, and a computer with [Android Studio](https://developer.android.com/studio).

1. On your phone, turn on **USB debugging**, then connect it to the computer.
2. In Android Studio, open the `App` folder of this project.
3. Choose your phone at the top and press **Run ▶**.

## Use it

1. Open **Add**, paste a song link and tap **Add**. This step needs internet.
2. Play a few songs and like the ones you enjoy. Home gets better as you listen.

If adding a song says the site is blocking requests, wait a while and try again.

## For developers

Run `./check.sh` to test and build. [AGENTS.md](AGENTS.md) explains how the code is organised.

MusicZ is free to use under the [MIT License](LICENSE).
