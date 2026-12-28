# Deco Music

Every song you have played, in one list you can search, sort and filter. An art deco Android app in the style of [Deco Weather](https://github.com/ejl191/weather), [Deco Outings](https://github.com/ejl191/art-deco-activity-tool-) and [Deco Calories](https://github.com/ejl191/art-deco-calories). No ads, and no account or key unless you export from last.fm inside the app.

## What it does

| Tab | Contents |
| --- | --- |
| Plays | Every single play. Search it, sort it by date, total plays, song, artist, album, genre or length, and filter it by dates and genre |
| Artists | Everyone you have played. Search and filter them, and sort by plays, name, genre, first or last played, listening time or number of songs |
| Library | The same plays added up by song, album or genre, sorted the same ways |
| Trends | Plays over time, top artists, songs, albums and genres, busiest hours and weekdays, for any stretch of time |
| Settings | Your files, phone listening, counting, the Listen button, song pages, lookups, colors |

Tap anything for its own page: its plays over time, when you first and last heard it, the albums and songs that belong to it, and every play.

### Album art and lyrics

Open a song to see the cover of its album and its lyrics. Album pages show the cover too. Both are kept once they have been found, so the page opens at once next time and works without a connection. Turn either off under Settings, Song Pages.

Covers come from the [Cover Art Archive](https://musicbrainz.org/doc/Cover_Art_Archive), which the Internet Archive and MusicBrainz run together. Lyrics come from [LRCLIB](https://lrclib.net/), a free service whose users write them down. Neither has everything, and lyrics can have mistakes. The covers and words belong to the artists, writers and labels, and none are part of this repository.

### Searching lyrics

When a phrase comes to mind but not the song, tap Lyrics above the list of plays or songs and type what you remember. The answer is every song you have played with those words, and the line they are in. Words may be a little off: "going home" finds "goin' home", and one word in four can be wrong. Those matches come after the exact ones. A search of the main list that finds nothing offers to look in the lyrics too.

LRCLIB can only search titles and artists, so the app fetches the lyrics of all your songs in the background, most played first, at about one a second while there is a connection. That is some 3 MB for 1,000 songs. The search itself happens on the phone and works offline. Turn the fetching off under Settings, Song Pages, Lyrics of every song. Then only songs you have opened can be searched.

### Searching

Every word has to match somewhere in the song, artist or album, in any order. Accents, capitals and punctuation do not matter, so `beyonce` finds Beyoncé and `acdc` finds AC/DC. Put quotes around words that belong together, such as `"dark side"`.

### Exploring similar artists

Open an artist and tap Explore similar artists. The list shows who you already play, with your plays, and who is new to you. Choose New to you to see only those. Tap a new artist to listen to them or to see who is similar to them, and so on for as long as you like.

The list comes from [ListenBrainz](https://listenbrainz.org/), a free service by the makers of MusicBrainz, which counts how often its listeners play two artists in one sitting. That alone would put the most famous artists first everywhere, so the app weighs it against how many people play each artist. Answers are kept for a month and work without a connection. Artists that few people play may have none.

### Sorting by several fields

Tap the line that says how a list is sorted, then Sort by several fields. Add as many as you like, choose a direction for each, and move them up or down. Each field decides the order where the ones before it are the same, for example artist, then total plays, then date played. Each list remembers its own order.

- Total plays is how often you have played that song over all time, even while a filter is on. In Artists and Library, plays are counted within the filter. When it is the last field, the plays of each song stay together.
- When another field follows a date, plays on the same day count as the same. Likewise lengths go by the second and listening time by the minute, or by the hour from ten hours on.

## Where plays come from

### Your past, from a CSV file

1. Open [lastfm.ghan.nl/export](https://lastfm.ghan.nl/export/) and enter your last.fm name.
2. Set the type to Scrobbles and the format to CSV, then save the file.
3. In the app, open Settings, Upload a CSV file, and choose it.

Upload a newer file whenever you like. Plays that are already there are not counted twice. The list of loved songs from the same site looks alike but is not a list of plays, so the app turns it down.

Other CSV files work too if they name their columns, with at least an artist, a song and a date in UTC.

### Any number of days, from last.fm itself

Under Settings, Export from last.fm does the same as that site without leaving the app, and goes back only as many days as you say. Enter your last.fm name and the number of days, or choose Everything, then tap Export. Add the result to your plays, save it as a CSV file with the site's exact columns, or both. Loved songs can be exported to a file too.

One day back starts at midnight yesterday. Plays that are already in the app are not counted twice, so overlap does no harm.

last.fm gives its data only to people with a key of their own. Make one on [last.fm's key page](https://www.last.fm/api/account/create) and paste it in once. Its [terms](https://www.last.fm/api/tos) ask for a Pro account, which is paid, from anyone who uses a key to read plays, allow personal use only, and do not allow a permanent copy in place of the API. The site has a key of its own, which this app does not use.

Powered by AudioScrobbler and [Last.fm](https://www.last.fm/).

### New plays, from your phone

Under Settings, This phone, allow notification access. That is the only way Android lets an app see what other apps are playing. From then on, songs are added as you play them.

A play counts by last.fm's rule: the song is longer than 30 seconds, and you heard half of it or 4 minutes, whichever comes first. Advertisements and podcasts are skipped. Known music players count from the start, and you can turn each app on or off. While a song plays, the top of Plays shows how long until it counts.

The phone sees only what plays on it or through it. For anything you play elsewhere, upload a newer CSV file. When the phone and a file both have a play, it is counted once, as long as their times are within 10 minutes of each other.

Android 17 can freeze an app that is not on screen, and a frozen app hears nothing. While phone listening is on, Deco Music therefore runs as what Android calls a foreground service. You will find it in Android's list of active apps, without a notification from Android 13 on. Stopping it there stops the listening too. If Android freezes the app all the same, Settings, This phone says from when until when. In that case, set battery use to Unrestricted in the app's info. The app also asks the players what they are playing once a minute, in case Android fails to pass something on.

Android sometimes stops an app from listening, above all when the app is updated. Deco Music checks for that after an update, when you open it and every half hour, and has Android start again. If Android will not, the Plays tab says so and leads to what you can do. On Android 13 and older an app cannot ask for that, so there you have to turn access off and on again.

If the switch for access is gray, Android is holding it back because the app did not come from a store. Tap it once, then open the app's info page, tap the three dots and choose Allow restricted settings.

## How songs are counted

Remasters, mono and stereo mixes and deluxe editions count as one song. Live versions, remixes, acoustic takes and covers stay separate. A song's page lists the titles that were counted together, and a switch in Settings counts them all apart.

## Genres and listening time

The CSV file has neither genres nor song lengths. The app looks them up at MusicBrainz in the background, most played first. MusicBrainz allows about one question a second and is often busy, so a long history can take hours to fill in.

- An artist gets up to three genres, the ones people voted for most. A song has its artist's genres.
- A song's length is the one that most of its releases share. Songs your phone plays bring their own length.
- Listening time is what the phone heard, or else the song's full length. Where lengths are missing, the app says "at least".

## Widget

Long-press the home screen, choose Widgets, then Deco Music. It shows your recent plays, or your top artists of the last seven days. You can set the metal, background and frame, and it resizes from one row upward.

## Privacy

Your plays stay on the phone, apart from the backup Android makes to your Google account if you have that turned on. The app does not read your notifications. Artist names and song titles are sent to MusicBrainz to look up genres and lengths, without any date or anything about you, and you can turn that off. When you explore similar artists, the ID of that one artist is sent to ListenBrainz, or its name to MusicBrainz if the ID is not known yet. ListenBrainz hears nothing before you ask.

When you open a song or album, its name, artist and album are sent to MusicBrainz to identify the album, and the album's ID to the Cover Art Archive for the picture. The title and artist of every song in your library are sent to LRCLIB for the lyrics, one by one in the background, without any date or anything about you. What you type into the lyrics search stays on the phone. LRCLIB requires apps to give an address, so it also gets the address of this page. It is the same for everyone who uses the app. You can turn each off. Covers and lyrics are kept on the phone and are not part of the backup.

When you export from last.fm, your last.fm name, your key and the dates are sent to last.fm, and nothing else. The key is kept in the app's own storage, so it is part of Android's backup too. It is not in the files the app saves.

Plays noted by the phone exist nowhere else. Use Settings, Upload a CSV file, Save a copy now and then. The copy can be uploaded on a new phone.

## Build

Needs JDK 17 or later and the Android SDK (platform 36).

    ./gradlew :app:assembleRelease                      # app/build/outputs/apk/release
    ./gradlew :core:test :app:testDebugUnitTest         # screenshots in app/build/shots

Set `LIVE=1` to also run the tests that call MusicBrainz, ListenBrainz, last.fm, the Cover Art Archive and LRCLIB.

`core` is plain Kotlin: files, titles, sorting, counting, the listening rule, MusicBrainz, ListenBrainz, last.fm, covers and lyrics. `app` is the Android UI, storage, the phone listener and the widget.

`core/src/main/resources/genres.txt` is the list of genres MusicBrainz recognizes, from `https://musicbrainz.org/ws/2/genre/all?fmt=txt`. MusicBrainz's core data, such as names and lengths, is in the public domain. Its tags, which the genres of an artist come from, are shared under CC BY-NC-SA 3.0, so this app has to stay non-commercial. ListenBrainz's data is in the public domain.

### Automatic versions

Every code change is tested. Changes on the default branch are then signed and published under [Releases](https://github.com/ejl191/art-deco-music/releases/latest) with a higher version number, so each installs over the last. This needs a repository secret named `SIGNING_KEY`: the base64 text of a zip of the `signing/` folder. Until it is there, changes are only tested.

### Signing

Release builds are signed with the permanent key in `signing/` (`deco-music.p12` and `signing.properties`). Git ignores that folder. Android only installs an update signed with the same key, so keep a private backup and copy the folder into the project root before building a release. Without it, the build produces `app-release-unsigned.apk`, which will not install. For testing, use `assembleDebug`.

Typefaces are Limelight, Poiret One and Josefin Sans, under the SIL Open Font License (see `licenses/`).
