# Putting Glow Launcher on Google Play

Drafts to paste into Play Console. Check each answer against the form's current wording before sending it.

## Before the first upload

1. Open a Google Play developer account.
2. Make the upload key. Keep the file and its passwords somewhere safe and private, never in this repository. Put the
   key in `signing/` with a `signing/play.properties` beside it (both are ignored by git) holding `storeFile`,
   `storePassword`, `keyAlias` and `keyPassword`.
3. Run `./gradlew bundlePlay`. The file to upload is `app/build/outputs/bundle/play/app-play.aab`.
4. Turn on Play App Signing when asked, so a lost upload key can be replaced.
5. Put `docs/privacy-policy.md` at a public web address and add that address to the listing.
6. Run a closed test. Newer personal accounts need 12 testers opted in for 14 days in a row.

The Play version is signed with a different key from the test APKs, so a phone with a test APK has to uninstall it
first. Save a backup in Glow before doing that.

## Store listing

**Name:** Glow Launcher

**Short description:** A home screen that glows when something matters, with an island around your camera.

**Full description:**

Glow Launcher is a home screen that lights up when something matters and stays quiet when it doesn't.

- Apps glow in their own colors, brighter when something is waiting
- A frosted-glass look by day and by night
- The Glow island: messages, music, calls, timers, directions and scores around your camera
- A light around the camera on the always-on display when you have a message
- Catch Up: the last 24 hours of messages and your news on one page
- Weather, calendar and your teams' scores on Home
- Search for apps, people and answers from one place
- Back up your setup and bring it back on a new phone

No accounts, no ads, no tracking.

Glow uses Android's AccessibilityService API to open your notifications when you swipe down on Home, turn the screen
off when you double-tap, draw the island over other apps and, if you choose, handle the volume buttons. It sees which
app is open so the island doesn't repeat it. It doesn't read your screen or what you type, and it saves and sends
nothing. The service is optional.

Glow isn't affiliated with ESPN, Google or the teams and apps it shows. Weather data by Open-Meteo.com.

## Accessibility declaration

- **Is it an accessibility tool?** No.
- **What it's for:** opening the notification shade and locking the screen from Home gestures, drawing the island over
  other apps, and optionally replacing the volume slider. It listens only for window changes, to know which app is in
  front, and has window content access turned off.
- **Video to record:** a fresh install, through setup to "Gestures and the island", showing the whole page, then
  "Agree and turn on", switching the service on, swiping down on Home, and the island showing a message.

## Other permissions

- **All installed apps (`QUERY_ALL_PACKAGES`):** a launcher's core purpose is showing, searching and opening every
  installed app.
- **Usage access:** optional, for suggested apps and the glow on returning Home.
- **Notification access:** optional, for unread glows, Catch Up, music and the island.
- **Contacts, calendar, approximate location:** optional; each is asked for where it's used.

## Data safety form

- **Approximate location:** sent to Open-Meteo to fetch the forecast. Optional, for app functionality, not kept by Glow.
  Declare it as leaving the phone and going to a third party.
- **Teams, news topics, feeds and city:** sent to ESPN, Google News, feed publishers and Open-Meteo as part of asking
  for that content. Check whether the form wants these declared.
- **Notifications, contacts, calendar, app activity:** used on the phone only, never sent.
- **Encrypted in transit:** weather, scores and news use https. **Accounts:** none. **Deletion:** uninstall or clear storage.

## Still to settle

- **ESPN scores** come from a feed ESPN doesn't officially offer to outside apps. Move to a licensed source, or accept
  that it may stop working.
- **Open-Meteo's free service** is for non-commercial use. Ask them whether an app that takes tips counts.
