# LinkWash

An Android app that cleans tracking junk off links before you share them.


  <img src="resources/demo.jpeg" alt="Example" width="150">

You share a link to LinkWash, it strips the trackers, and the normal share sheet pops back up with the clean version. Pick WhatsApp or whatever you were going to use anyway. One extra tap, Boom, Trackers gone and you continue sharing it wherever you intended.

The motivator was me getting tired from my Instagram profile popping up when i share reels or profiles to someone. more so on my alt accounts  

## What it does to a link

```
youtu.be/dQw4w9WgXcQ?si=abc123&t=42
  -> youtu.be/dQw4w9WgXcQ?t=42

instagram.com/reel/XYZ/?igsh=abc
  -> instagram.com/reel/XYZ/

amazon.in/Some-Long-Title/dp/B0XXXXXXXX/ref=sr_1_3?tag=x-21&keywords=foo
  -> amazon.in/dp/B0XXXXXXXX
```

The timestamp on the YouTube link survives. The share ID doesn't.

## Using it

**From the share menu.** In any app, hit Share, pick LinkWash. A toast tells you how many trackers it removed, the clean link is already on your clipboard, and the share sheet reopens so you can pick where it goes.

**From the clipboard.** If you copied a link and can't share it (a browser address bar, a chat message), open LinkWash. It reads your clipboard, cleans the link and shows it. Then Copy or Share. Opening the app never overwrites your clipboard by itself, only the buttons do.

## How it cleans

Roughly in this order:

1. Unwraps redirect links. Links from Google, Facebook, Instagram, YouTube, Reddit, DuckDuckGo and a few others hide the real address inside a parameter, so it pulls that out. Bing's are base64 encoded, so it decodes those too.
2. Strips AMP (`amp.` hosts, `/amp` paths, `?amp=1`).
3. Follows short links (bit.ly, t.co, amzn.to and friends) to find where they actually go. Optional, see below.
4. Switches mobile hosts (`m.`) to the desktop address and drops `;jsessionid`.
5. Rebuilds Amazon links as plain `/dp/ASIN`. That removes the affiliate tag, the `ref=` junk and the long title.
6. Filters query parameters. Sites it knows (YouTube, Instagram, TikTok, X, Reddit, Spotify, LinkedIn, Facebook and some more) get an allow-list: only the parameters that matter are kept. Everything else gets a blocklist of about 100 known trackers, a few prefix families like `utm_`, and a name pattern for things like `tracking*` and `*clickid`.
7. Forces https, sorts the parameters and drops the `#fragment`.

## Options

| Option | Default | What it does |
|---|---|---|
| Resolve short links | on | Follows bit.ly-style links to the real target |
| Privacy frontends | off | x.com becomes fxtwitter.com, Reddit becomes old.reddit.com |
| Remove fragments | on | Drops everything after `#` |
| Remove www. | off | Does what it says |


## Things i am not sure of

- I haven't tested this on variety of links out there, so lets call it beta.
- It's aggressive on sites it doesn't know. Parameters called `ref`, `source`, `tag`, `keywords` and `context` get removed everywhere, and on a site that uses one for real content, the link will break. Google is on a strict allow-list too, so some Maps links may lose something they need.
- Some links can't be saved. Reddit's `/s/` share links and `vm.tiktok.com` links aren't resolved, so whatever is baked into them stays.
- The lists are hand-written. Sites change their tracking all the time. They are found in `LinkCleaner.kt` and are easy to edit. PRs welcome.
