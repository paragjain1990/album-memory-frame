# Album Memory Frame

![Album Memory Frame on a Mi TV (album photos blurred)](docs/screenshot.jpg)

Turn your TV into a memory frame. Share Google Photos albums with a link, scan a QR code once, and your pictures
play as the screensaver. The TV keeps only the next few pictures, plays its last ones when the internet is down,
and one phone page manages all your TVs.

A system screensaver for Android TV / Google TV that plays **Google Photos shared albums**. You keep as many
albums as you like (up to 150), share each by link, and add or remove them from your phone. The TV never stores
the albums: it holds only the next few pictures and fetches the rest as they come up.

Package `com.cyt.albumdream`. It shows as **Album Memory Frame** in the TV's screensaver settings
and in the app list. The first time you open it, a seven-step guide explains the app with a picture per step; the
steps that the TV can do (show the QR code, turn on Edit, start the screensaver, open the Idle list) have a
**Try it** button that does it for real. The **Guide** button brings the guide back, at the next step.
Status: early; tested on one TV.

## How it works

1. In Google Photos: open an album, **Share, Create link, Copy link**.
2. On the TV, open **Album screensaver**. The **+** tile is always first; then the albums (cover, title, picture
   count, green tick when the album is part of the screensaver). OK on an album **plays it now**. **Edit** switches
   to select mode, where OK ticks or unticks albums; **Start now** plays all ticked albums. **Idle** (1 to 20 min)
   sets when the TV starts the screensaver by itself (it changes the system screen-off timeout; needs
   `adb shell appops set com.cyt.albumdream WRITE_SETTINGS allow` once). **Every** sets seconds per picture.
3. To add albums press the **+** tile or **Phone**. A QR code appears; scan it with your phone (same Wi-Fi). The phone page shows the same grid. **+** adds a link. **Edit** shows ticks and a remove button on
   each album; tap an album to see its pictures and tick single pictures on or off.
4. Playback settings (seconds per picture, random order) are on the TV and on the phone page.

Only `https://photos.app.goo.gl/...` and `https://photos.google.com/...` links are accepted.

### Cache and offline

- The TV keeps only a small rolling cache: at most 10 pictures on disk, fetched about 5 ahead of the one on
  screen. Only the picture list and album covers are kept for every album.
- Pictures play in random order (or album order if you turn Random off).
- If the TV cannot reach the internet, it plays pictures from the cache. When it is online again it takes the
  latest list from each album (Google sends no notice when an album changes, so the TV re-reads each album every 1, 2 or 4 hours, 2 by default: the **Auto-refresh** button on the TV, or *Check albums for new pictures* on the phone page. A background service checks every 10 minutes, and the screensaver, the app and the refresh button also trigger it).
- A failed refresh (offline, or Google changed the page) keeps the last good list.

**Unofficial, and it can break.** Google has no supported way for a TV app to list a shared album without a
sign-in, so this reads the public share page. Anyone who has an album's link can see it; turn link sharing off
in Google Photos to stop it. The app asks for the INTERNET permission only and never signs in to a Google
account.

## The phone page, pairing and several TVs

The TV runs the page in the background (a small foreground service, started again after a reboot) on port 8080
(8081 to 8089 if taken). A phone must be **paired** once, in either way:

- scan the QR code in the TV app (**+** tile or **Phone**; the code works only while that screen is open), or
- open `http://<tv address>:8080/` on the phone, tap *Show code on the TV*, and type the 4-digit code the TV shows
  (3 tries, 2 minutes; Back on the TV cancels).

Pairing gives the phone a random key in a cookie (HttpOnly, SameSite=Strict). The TV keeps up to 20 keys;
**N phones paired** on the TV screen forgets them all. API calls also need a custom header, so another web page
cannot send them from a browser. Only home-network addresses are served, requests are small and time out, links
are checked to be Google Photos share links, and the page has a strict Content-Security-Policy. It is plain HTTP
on the home network, like a printer's setup page.

**Phone icon:** in the phone browser's menu choose *Add to Home screen*. The page has a web manifest and icon, so
the icon opens the page directly. (Over plain HTTP, Chrome makes it a shortcut rather than an installed app.)
Give the TV a fixed address in the router (DHCP reservation) so the icon keeps working.

**Several TVs:** name each TV (**TV name** on the TV, or on the phone page). Every TV announces itself on the network
(mDNS `_albumtv._tcp`). On the phone page, the dropdown in the header lists your TVs; *+ Add another TV* lists
TVs it can see, shows a code on that TV, and pairs the two TVs. After that one page manages all of them: choosing a
TV in the dropdown switches the whole page to its albums and settings (the TV you are connected to passes the calls
on). *Copy these albums to other TVs* replaces the other TVs' album lists and playback settings with this one's.

## Install

JDK 17, Android SDK 34 and `adb` on your PATH; the TV needs network debugging on.

```sh
TV_HOST=192.168.1.50 bash build-and-install.sh --screensaver
```

`build-and-install.sh --uninstall` removes the app and clears the screensaver setting if it points here. Add `--screensaver` to install to make it the TV's screensaver (or pick it in the TV's settings).

## Not done yet

- Big albums: only small albums tested; the list is capped at 2000 pictures per album.
- Adding single pictures from Google Photos' Print menu, with the TV announcing itself as a printer.
- Tests on more TVs.

## Name and trademarks

"Google Photos" is a trademark of Google LLC. This is an independent, unofficial project: it is not made,
endorsed or sponsored by Google. The app's own name is **Album Memory Frame**; "Google Photos" appears only in plain
text to say what the app works with (shared albums), as Google's brand guidelines allow. It does not use Google's
logos or wordmarks.

## Credits

The background pictures are from Wikimedia Commons under their photographers' licences; see [CREDITS.md](CREDITS.md).
