[![Build](https://github.com/Eugeniusz-Gienek/SwarmUI-Android/actions/workflows/build.yml/badge.svg)](https://github.com/Eugeniusz-Gienek/SwarmUI-Android/actions/workflows/build.yml)

# SwarmUI Android

<img src="fastlane/metadata/android/en-US/images/icon.png" width="96" align="right" alt="icon">

A native Android app for [SwarmUI](https://github.com/mcmonkeyprojects/SwarmUI), the server that generates images and videos on
your own graphics card. It's not the web page in a frame: every button, field and list is Android's own.

[<img src=".github/badges/apk.png" alt="Download the APK" height="48" align="middle">](https://github.com/Eugeniusz-Gienek/SwarmUI-Android/releases/latest)
[<img src=".github/badges/obtainium.png" alt="Get it on Obtainium" height="48" align="middle">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.eugeniusz_gienek.swarmui%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FEugeniusz-Gienek%2FSwarmUI-Android%22%2C%22author%22%3A%22Eugeniusz-Gienek%22%2C%22name%22%3A%22SwarmUI%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%7D%22%7D)
[<img src="https://f-droid.org/badge/get-it-on.png" alt="Get it on F-Droid" height="72" align="middle">](https://eugeniusz-gienek.github.io/SwarmUI-Android/fdroid/repo?fingerprint=A0CC947EE80AA887867C409480AE14CA1112CC8BDE95E4F4982A19698A14DD3B)

The first button opens the newest release, tap the file ending in `.apk` there. It's for Android 8 or newer. With Obtainium or F-Droid you also get the updates. [More about that](#download)

**This is an unofficial app.** It's not made, checked or supported by the SwarmUI project. If something in the app doesn't work,
please tell [me](https://github.com/Eugeniusz-Gienek/SwarmUI-Android/issues) and not them.

You need a SwarmUI that's running somewhere, on your computer or on a server. The app doesn't generate anything on the phone.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="160" alt="Generating, with a live preview">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="160" alt="The fields, the way SwarmUI describes them">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="160" alt="The gallery">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="160" alt="Sharing with or without the prompt">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="160" alt="A certificate from your own root CA, and what to do about it">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.jpg" width="160" alt="Privacy settings">
</p>

## What it does

- **All of SwarmUI's fields.** The app asks the server which ones it has, so a new parameter, or one from an extension, is there without
  an update of the app. Basic and advanced ones, groups, search, and an explanation for each
- **Live previews** while it generates, several pictures at once, the queue, and a stop button that stops
- **No accidents while scrolling**: the prompt and everything else fold up separately, down to the picture and the Generate button. Sliders only move when you pull
  their knob, over round values and without slipping when you lift the finger. − and + next to them make exact steps, and any value can be typed
- **Prompts on a phone**: tap a word and make it stronger or weaker, suggestions while you type (if SwarmUI has a word list),
  LoRAs, embeddings, wildcards, regions and segments from a menu instead of from memory
- **Init images and masks**: from the phone, the gallery or another app, and you paint the mask with your finger
- **Gallery** of everything on the server, with search, folders and stars. Take over the settings of any picture, with one tap, also from a file. Or
  only one of them
- **Removing the background** of any picture, with SwarmUI's own tool for it
- **Pictures in the shape of your phone or tablet**: "This screen" is one of the resolutions, upright and sideways
- **Downloading models** from CivitAI, Hugging Face or any link. Paste the link, or share it from the browser to the app. It fills in what CivitAI knows
  about it, the server does the download, and there's a "Use" button at the end. Keys for what only your account can get are entered here as well
- **LoRAs with their picture and their keywords**, for the prompt and for the negative prompt, each of them one tap away. If one doesn't fit the model, there's a sign
- **Models**, LoRAs, VAEs, embeddings, wildcards: what they are, what fits, keywords, loading them, and editing what's written about them: title, keywords, usual weight, preview picture and so on
- **What's new on the server** is there when you open the models: the app asks SwarmUI to look into its folders. If something that you've chosen was deleted or
  renamed, it says so before generating
- **A picture you like** can become the phone's wallpaper, or its screensaver together with others
- **Presets**, the same ones as in the browser
- **How long the prompt is** for CLIP, and into which tokens it's split
- **The server**: memory, graphics cards, backends, the log live
- Generating goes on when you leave the app, and it tells you when it's done. If the phone loses the connection in the middle, the app
  gets the pictures afterwards
- **Tablets**: picture and fields next to each other when it lies, a big picture on top when it stands
- Several servers, light, dark and black, in English, German, Spanish, Finnish, French, Polish, Portuguese and Ukrainian. SwarmUI's fields are
  translated too, as far as the app knows them. The English name is always one tap away, the search finds both, and a switch brings the English ones back

## Behind a proxy

Most people who reach their SwarmUI from outside have something in front of it, so that's not an afterthought here:

- **https with your own root CA.** Choose the CA's file in the app and that's it. If it's already installed in Android, that works too.
  Or trust exactly one certificate by its fingerprint
- **User name and password** of the proxy (basic auth), or any other `Authorization` header
- **SwarmUI's own accounts**
- **Addresses in a folder**, like `https://home.example/swarm`

If something doesn't work, the app says what it is (the CA is unknown, the certificate has another name, SwarmUI is off or
still starting...) and what helps, instead of "network error". If it may come back by itself, the app keeps trying and goes on as soon as it's there.

For nginx, these lines belong into the `location`. Without the first three there are no live previews, SwarmUI sends them over a websocket.
Pictures still get made.

```nginx
location / {
    proxy_pass http://127.0.0.1:7801;

    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";

    proxy_set_header Host $host;
    proxy_read_timeout 1h;
    client_max_body_size 200m;
}
```

## https

Over plain http, everybody on the way can read along: prompts, pictures, and the password if there is one. At home, in your own network, that can be
fine, and a VPN like WireGuard or Tailscale encrypts everything anyway. For everything else https is worth the half hour. That's why the app shows a small open lock
next to the server's name if there's none. Tap on it, and you can hide it if that's fine for you.

With a domain that's reachable from outside, [Caddy](https://caddyserver.com/docs/quick-starts/reverse-proxy) gets the certificate by itself. For a server at home,
your own CA does it. These commands make one, and a certificate for the server (put in your own name and address):

```sh
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -days 3650 -keyout ca.key -out ca.pem \
  -subj "/CN=Home CA" -addext "keyUsage=critical,keyCertSign,cRLSign"
openssl req -newkey ec -pkeyopt ec_paramgen_curve:P-256 -nodes -keyout swarm.key -out swarm.csr -subj "/CN=swarm.home"
printf "subjectAltName=DNS:swarm.home,IP:192.168.0.5\nextendedKeyUsage=serverAuth\n" > swarm.ext
openssl x509 -req -in swarm.csr -CA ca.pem -CAkey ca.key -CAcreateserial -days 825 -extfile swarm.ext -out swarm.pem
```

Then in nginx, together with the `location` from above:

```nginx
server {
    listen 443 ssl;
    server_name swarm.home;
    ssl_certificate     /etc/nginx/ssl/swarm.pem;
    ssl_certificate_key /etc/nginx/ssl/swarm.key;

    # location / { ... }
}
```

`ca.pem` goes to the phone, and the app asks for it when it connects. `ca.key` stays with you and goes nowhere: whoever has it can make certificates that
your phone believes.

## Your prompts are yours

- The app talks to your servers and to **nobody else**. No tracking, no crash reports, no ads, no library of anybody's in it. The whole network
  code is in [one folder](app/src/main/java/io/github/eugeniusz_gienek/swarmui/net), if you'd like to check
- **Prompts and init images aren't kept on the phone.** Swipe the app away and they're gone. There's a switch to have the last ones back the next
  time, it's off, and if you turn it on, prompts are encrypted with a key that never leaves the phone's key store. What stays without it are the
  numbers and choices: steps, size, model
- **A history of your prompts**, positive and negative, if you turn it on. It's off, too. It's a file of its own, encrypted with a key of its own, without the
  pictures. Clean up what's older than a week, or everything: then the key is thrown away with it
- Pictures you've looked at are cleared when the app closes. That's a switch, too
- The keyboard is asked not to learn from what you write (it's up to the keyboard if it listens), and the autofill service doesn't get to see it
- The notification doesn't show the picture or the prompt, unless you want the picture there
- Sharing a picture offers "only the picture" first. SwarmUI writes the prompt and all settings into its files, videos included, so whoever gets
  the full file gets the prompt. Saving to the phone can leave it out, too. If it can't be taken out of a file (Ogg sounds), the app says so
  instead of pretending
- Photos, videos and sounds from the phone go to the server without the place, the time and the camera that phones write into them
- A password never goes out without encryption, unless you've typed `http://` or said yes when the app asks
- App lock with the phone's fingerprint or PIN, if you want one. It asks every time you come back, or only after a few minutes if you prefer, and always
  when the screen has been off. It also hides the app in the app switcher
- Nothing goes into Android's cloud backup

**What's up to the server:** SwarmUI saves every picture there, with the prompt inside, and often a part of it in the file's name, unless "Save Files" is off
in its user settings. Whoever can get at that folder can read it. The app looks how it's set and tells you in its settings, for each server. If it's on, there's a
switch to leave out the pictures from this app. Then only what you save yourself stays. It can't switch saving on if it's off on the server. And without
[https](#https) others may be able to read along.

More in [PRIVACY.md](PRIVACY.md).

## What it can't do

- Install SwarmUI, add backends or change the server's configuration. There's a button that opens it in the browser for that
- ComfyUI's node editor. A finger is the wrong tool
- The grid generator and other tools from the Tools tab. Their results open from the gallery

## Download

The buttons are [at the top](#swarmui-android). APKs are attached to the [releases](https://github.com/Eugeniusz-Gienek/SwarmUI-Android/releases), for Android 8 and newer.
[Obtainium](https://github.com/ImranR98/Obtainium) can follow them for you.

There's also an F-Droid repository with the same APKs, for F-Droid and the other apps that read F-Droid repos.
[Open it on your phone](https://eugeniusz-gienek.github.io/SwarmUI-Android/fdroid/repo?fingerprint=A0CC947EE80AA887867C409480AE14CA1112CC8BDE95E4F4982A19698A14DD3B), or add it in the app under
Settings → Repositories:

```
https://eugeniusz-gienek.github.io/SwarmUI-Android/fdroid/repo?fingerprint=A0CC947EE80AA887867C409480AE14CA1112CC8BDE95E4F4982A19698A14DD3B
```

It gets a new version a few minutes after the release is out.

## Permissions - just these

- **Network**, to talk to your server, and to see if it's Wi-Fi
- **Notifications**, for the progress and for when it's done. It works without
- **Running in the background** while something is being generated, only then
- **Fingerprint or PIN**, only if you switch the app lock on. The app only hears yes or no from Android
- **Storage**, only up to Android 9, and only when you save a picture
- **Wallpaper**, only when you tap "Set as wallpaper"

## Checking the APK

All APKs from here are signed with the same key. To check one with [AppVerifier](https://github.com/soupslurpr/AppVerifier), copy
this:

```
io.github.eugeniusz_gienek.swarmui
AC:7E:8C:83:60:54:20:4E:C2:68:5D:34:C6:4A:86:1A:31:1D:43:CE:5C:05:BE:E0:A3:CD:D3:A1:79:B5:0F:BD
```

Or on a computer: `apksigner verify --print-certs swarmui-android-*.apk` should show the SHA-256 digest
`ac7e8c836054204ec2685d34c64a861a311d43ce5c05bee0a3cdd3a179b50fbd`.

## Building

JDK 17 and the Android SDK, then `./gradlew assembleDebug`. The app uses nothing but Android itself, no libraries.

Every push gets tried on emulated phones, Android 8 and 16, with a real SwarmUI behind a real nginx, with https from its own root CA and a password.
Only the graphics card is missing there: [tools/test-server](tools/test-server) has a script that pretends to be ComfyUI and paints hills
instead of asking a model. That's also where the pictures in the screenshots come from. You can start it on your computer to try something without
waiting for a real model.

## Thanks

To mcmonkey and everybody who works on [SwarmUI](https://github.com/mcmonkeyprojects/SwarmUI) (MIT). This app would be an empty window without it. "SwarmUI" in the name
only says what the app is for.

## License

[GPL-3.0](LICENSE)
