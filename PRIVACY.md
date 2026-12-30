# Privacy

The app talks to the SwarmUI servers that you enter, and to nothing else. There's no account with me, no tracking, no crash
reports, no ads, and no library that could do something like that behind your back. I don't get anything, not even that you use it.

## What stays on the phone

In the app's own storage, where other apps can't look:

- your servers: name, address, user name, certificates. Passwords, keys and tokens are encrypted with a key from Android's key store
- what you've set on the Create page **without** the prompt, the negative prompt, other free text and pictures: which model, size, steps, LoRAs and so on.
  It's encrypted the same way
- the app's own settings

## What stays only if you want it

- **The last prompt and init image**: Settings → Privacy → "Remember the last prompt and init image", off at first. Without it they're gone when you swipe the
  app away. The prompt is encrypted. Init images are copies in the app's own storage
- **A history of your prompts**: Settings → Privacy → "Prompt history", off at first. The last 300 prompts you've generated with and their negative prompts, with
  the time, without pictures. They're in one file, encrypted with a key of its own. If you switch it off or clean up everything, the file is deleted and the key with
  it, so nobody can read what may be left of it on the storage chip
- **Pictures you've looked at**: "Keep pictures I've looked at", off at first. Without it they're cleared when the app closes, or at the next start if Android has closed it
- **Finished pictures in the phone's gallery**: only when you tap Save, or switch on "Save to the phone". There, other apps with access to your
  photos can see them, and some upload them to their cloud. "Save without the prompt" leaves out the prompt and the settings, which SwarmUI writes into the
  files
- **Pictures in the screensaver**: only the ones you've chosen for it. They're copies in the app's own storage, without the prompt, until you remove them in Settings.
  Whoever sees the charging phone sees them, also while it's locked

If Android closes the app in the background to make room, it hands the app back what was written, from the phone's memory. It isn't put into the storage.
If you swipe the app away while a picture is still being made, it goes on until that's done, and the prompt stays in the phone's memory until Android ends the app.

None of it goes into Android's cloud backup or to a new phone. Uninstalling the app removes everything, except the pictures that you've saved to the phone.

## What other apps get

- The **keyboard** is asked not to learn from prompts. If it does it anyway, the app can't know that
- **Notifications** say how far it is and when it's done, without the prompt. The picture is in there only with "With the picture"
- When you **share** a picture, the chosen app gets this one picture. "Only the picture" leaves out the prompt
- What you **copy** is in Android's clipboard, like everything you copy. Prompts are marked as sensitive there, so Android doesn't show them in its little preview
- A picture that you set as **wallpaper** belongs to Android then, without the prompt. Other apps may be able to see the wallpaper
- An explanation of a field goes to a **translator app** only if you tap on "Translate with another app". There's nothing of yours in it
- "Open in the browser" gives the browser the address of your server, not the password

## What goes to the server

- What you've written and set, and the pictures, videos and sounds that you've picked for it. Phones write into those where and when they were
  recorded and with what. The app takes that out before anything is sent, without making the picture or the video worse. If it can't, it asks you first
- Your password, but never without encryption unless you've agreed to that: by typing `http://` in front of the address, or when the app asks

While you write a prompt, the app asks your server how many tokens it has. That's a question to your own SwarmUI, nobody else sees it.

**Keys for CivitAI and Hugging Face** go to your server, which downloads with them. The app doesn't keep them. When you download a model, it's your server that talks
to CivitAI or Hugging Face, also for the description and the example picture. The phone itself never does, unless you open a page in the browser.

## What happens on the server

That's not up to the app. SwarmUI saves pictures with their prompts in its output folder, unless "Save Files" is off in its user settings, writes a log, and whoever
runs the server can see both. The app's settings say how it's set, for each server. "Don't keep new pictures on the server" asks SwarmUI not to save the ones from this app.

What you edit about a model is written into its file on the server or next to it, so everybody who uses the server sees it.

A model that you download with the app is fetched by the server, from the address that you've entered.
