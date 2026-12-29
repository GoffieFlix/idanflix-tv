# IDANFLIX for Android TV 0.5.21, public edition

A changed version of Jellyfin for Android TV 0.20.3 (https://github.com/jellyfin/jellyfin-androidtv),
by the Jellyfin contributors. It is not an official Jellyfin app. What was changed, and when: docs/IDANFLIX-CHANGES.md
and the notice at the top of each changed file.

Licence: the app as a whole is distributed under the GNU GPL version 3, because one library in it
(media3-ffmpeg-decoder) is available only under that version. Jellyfin's code was published under version 2,
see LICENSE. No warranty.

Build: JDK 21 and the Android SDK, then

    ./gradlew assembleRelease

This is a separate edition, not the exact source of every build of IDANFLIX: other builds have features that are not
here. The complete source of any such build is free of charge for anyone who asks: https://goffieflix.github.io/idanflix-tv

The app asks for the address of a Jellyfin server on its first start. No server, account or content comes with it.
