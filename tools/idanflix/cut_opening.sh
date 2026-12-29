#!/bin/sh
# The app's copy of the chosen opening (spec 4.15, mockups/75i-sound-7-real.mp4): cut before the fade to the
# sample "who is watching" screen at 4.22 s. Picture untouched; the sound gets a short fade so the cut does not click.
# Usage, from the repository root: sh tools/idanflix/cut_opening.sh <path to 75i-sound-7-real.mp4>
ffmpeg -v error -y -i "$1" -t 4.2 -c:v copy -af afade=t=out:st=4.05:d=0.15 -c:a aac -b:a 160k -movflags +faststart \
	app/src/main/res/raw/idanflix_opening.mp4
