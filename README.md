# DashPlay

DashPlay is a YouTube player for Android Auto, made for car screens. I forked [Fermata Media Player](https://github.com/AndreyPavlenko/Fermata) by Andrey Pavlenko and contributors and cut it down to YouTube only. This is a hobby project, tested by one person in one car.

<img src="screenshots/player.jpg" alt="Player with the car controls" width="100%">

## What it does

DashPlay loads YouTube's mobile site and puts its own car-sized controls on top.

- Controls sized for the head unit
- 10 second skip by button or double tap
- Next and previous buttons
- Voice search with a chime when it starts listening
- Swipe up for related videos and comments while the video keeps playing in a mini player
- Captions button
- Audio keeps playing in the background
- Picks up where it was after a crash

Audio and video can be out of sync in a car because car speakers play late. DashPlay can delay the picture to match. It can measure the delay itself by playing test sounds through the car and listening with the phone's microphone.

## Screenshots

<p>
  <img src="screenshots/search.jpg" alt="Search results" width="49%">
  <img src="screenshots/settings.jpg" alt="Settings panel next to the video" width="49%">
</p>
<p>
  <img src="screenshots/sync.jpg" alt="Audio and video sync page" width="49%">
</p>

Taken on an emulator at car screen size. The films shown are Big Buck Bunny (c) 2008 Blender Foundation, www.bigbuckbunny.org, CC BY 3.0, and Blender Studio open movies.

## How it works

The app shows YouTube's mobile site in a WebView. Login, search and recommendations all come from YouTube's site itself. DashPlay only puts its own controls over it.

When the picture is delayed, frames go through a small WebGL frame buffer. Video quality is not capped.

## Why I made it

I wanted to use YouTube on my car display without mirroring, and I also wanted video while standing still so it's not sound only. Fermata was there, but it is too heavy with all its other features, like folder playback, and the player sits at the bottom. I only wanted YouTube and the YouTube feel, without all the bloat and overlays.

## Safety

By default, the picture only shows while the car is parked. While the car moves, the picture is covered and the audio continues. If the car does not report its state, DashPlay treats it as moving.

Do not watch video while driving. I recommend against it.

## Installing

Android Auto does not allow unofficial apps like this one. There is no install guide here, and I do not give support for installing it. I do not endorse workarounds, though the curious will figure it out.

The Android Auto library (`aauto.aar`) is not included because it is not mine to license.

## Credits and licence

DashPlay is a fork of [Fermata Media Player](https://github.com/AndreyPavlenko/Fermata) by Andrey Pavlenko and contributors. Like Fermata, it is licensed under GPL-3.0. Anyone can use, change and share it under that licence.

Not affiliated with or endorsed by Google or YouTube.
