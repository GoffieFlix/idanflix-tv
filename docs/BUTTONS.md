# Every button, menu line, long press and Back

Checked in the code on 25.12.26, for 0.4.0. "Off" is our service answering 404 on `/me` or `/home`, as on the
server today; an error or silence is a moment's trouble: the button stays and says that it failed. Unless a row says
otherwise: a call that takes more than 0.4 s shows "רגע" (card menus) or leaves the page as it was, a failure is said at
the bottom, one press is one action, and it works the same for the owner, an adult and a shared profile.
Test names are in `app/src/test/kotlin/org/jellyfin/androidtv/idanflix/`; "code" means read and not covered by a test.

## Everywhere

| Button | Does | Off | Slow or failing | Who | Test |
|---|---|---|---|---|---|
| בית, סרטים, סדרות, חיפוש | resting on one opens its page, OK also goes into it; opaque live pages slide beside each other while the top menu stays still; a tab replaces a tab, so Back goes home | same | quiet card shapes; answers wait until the slide ends; pictures keep their soft crossfade | all | ScreenTests, TransitionTests, PagesTests |
| the name | opens the quick switch; Back closes it | same | - | all | ScreenTests `quick switch` |
| quick switch: a person | moves to them; asks for a code when there is one | an adult with a code cannot get in | server down page | all | StartTests |
| quick switch: הגדרות | settings grow from the name button; Back shrinks to the name and focuses it | same | the page underneath stays still and opaque | all | FourthScreenTests, PagesTests |
| quick switch: אודות | version, licences and source, privacy; grows from the name; Back shrinks to the name and focuses it | same | - | all | FourthScreenTests, PagesTests |
| Back on the home page | leaves the app | same | - | all | code (upstream) |

## Long press on a card (home, films, series, search, similar)

| Line | Does | Off | Slow or failing | Who | Test |
|---|---|---|---|---|---|
| להתחיל / להמשיך לצפות | plays from the place kept | same, no recap or Hebrew question | waits at most 2.5 s for our service | all | ButtonTests, PagesTests |
| להתחיל מההתחלה (a film or episode with a saved place) | plays it from 0 | same | like the line above | like the line above | ButtonTests, FullScreenTests |
| לדף הסרט / הסדרה | the title page; not shown on an episode of that page | same | server down: says so and goes back | all | ButtonTests |
| לסמן שראיתי / שלא ראיתי | marks, then "ביטול" for 10 s, which also puts the place back | Jellyfin does it | says it failed | all | ButtonTests, StoppedTests |
| the same on a whole series | asks first, since every episode is marked; no undo, the menu offers the opposite | same | says it failed | all | ButtonTests |
| אהבתי, לא בשבילי | says so; already said: takes it back | Jellyfin does it | says it failed | all | ButtonTests |
| library title: לרשימה שלי / להסיר מהרשימה | toggles Jellyfin favourite only; refreshed in My list on home, including service home | Jellyfin does it | says it failed; offered once the current favourite state is known | all | ButtonTests, PagesTests |
| דיווח על בעיה, and its 7 reasons | sends the report | kept on the TV up to 30 days, and says so | kept, goes by itself | all | ReportsTests, ButtonTests |
| להפסיק לעקוב אחרי הסדרה, להסיר מהמשך צפייה (only in "להמשיך לצפות") | takes it out, with "ביטול" | this TV remembers it and says "בטלוויזיה הזאת"; no place or mark is lost; playing it again brings it back; our service hears it when it is there | focus stays on the card; a failing undo says so | all | StoppedTests, ButtonTests |
| Back in a menu | closes it, focus on the card | same | - | all | ScreenTests |

## Home

| Button | Does | Off | Who | Test |
|---|---|---|---|---|
| נגן, פרטים, לרשימה שלי | play, title page, on or off the list | same (the list is Jellyfin's) | all | ScreenTests, code |
| מה נראה ביחד? | the picking game | not shown | shared only | ThirdScreenTests |
| a card, short press | its page | same | all | ScreenTests |
| first start, first tastes: הבנתי / סיימתי / לדלג | go on to the home page | same | tastes: not shared | FourthScreenTests, PagesTests |
| safe home: a card, חיפוש, לנסות את הבית הרגיל | play, search, the usual home; no long press here | same | all | FourthScreenTests, SafetyTests |

## Title page

| Button | Does | Off | Who | Test |
|---|---|---|---|---|
| נגן / להמשיך | as in the menu, with the "together or only me" question first | no questions | all | PagesTests, ScreenTests |
| קדימון | another app plays it, or says there is none; not shown without a trailer | same | all | code |
| לרשימה שלי, like, dislike | on and off; list changes appear when returning to home, including service home | Jellyfin does it | all | PagesTests, code |
| דיווח על בעיה | as in the menu | kept on the TV | all | ReportsTests |
| the recap card and button | plays the recap, "לדלג" goes on | not shown | all | FourthScreenTests, RecapTests |
| an episode, short and long press | plays; its own menu | same | all | ButtonTests |

## Films, series, search

| Button | Does | Off | Who | Test |
|---|---|---|---|---|
| הכול, ז'אנרים, אוספים, עוזב בקרוב | parts of the library | only "הכול" | all | ScreenTests, NextScreenTests |
| down from the tabs, sort or genre chips into the cards | the first card of the row, or the one last focused in it | same | all | FullScreenTests |
| a card that is leaving | keeps it 30 days, with "ביטול"; "עדיין רוצים?" asks | there are none | shared: asks in whose name | NextScreenTests, LeavingTests |
| search keys, לנקות, אבג/ABC/123 | type | same | all | ScreenTests |
| לדבר | not shown: build switch `idanflix.voice` | - | - | FourthScreenTests |
| seasons: כל הסדרה, a season | asks for it; a season that is here leads to its page | not reached | all | ButtonTests, NextScreenTests |

## Settings and accessibility

| Button | Does | Off | Who | Test |
|---|---|---|---|---|
| next episode, intro, still watching, subtitles, opening video, background | change at once, kept on the TV | same | all | ButtonTests |
| שמות הסרטים והסדרות, תמונת הפרופיל | names in English, picture | not shown | all | ButtonTests |
| קוד אישי | set, change, remove | not shown | not shared | NextScreenTests, CodeEntryTests |
| להתנתק מהטלוויזיה הזאת | signs out here, then "who is watching" | same | all | StartTests, HouseholdTests |
| the lines of accessibility | change at once | same | all | FourthScreenTests, A11yTests |
| Back | one page up, then out | same | all | code |

## Who is watching, signing in

| Button | Does | Off | Who | Test |
|---|---|---|---|---|
| a card | lets in, with the code where one is needed | a code cannot be checked: says so | all | StartTests, WhoIsWatchingTests |
| הוספה | a person or a shared profile | straight to a person | all | ButtonTests (who, off) |
| the pencil beside a name (here and in the name menu), or a long press on a card: picture, a shared profile's name, sign out | asks for the code first | only sign out; with a code it says it cannot be checked | all | StartTests |
| the code on screen, name and password | sign in; Back returns | same | all | ScreenTests |
| server address, on the first start | connects; a wrong one is asked for again | same | all | StartTests |
| privacy: the box | marks and unmarks; empty at every entry | same | whoever has not agreed yet | ConsentTests, StartTests |
| privacy: אישור והמשך | only when the box is marked: keeps the answer and opens the profile | kept on this TV, sent later | same | ConsentTests, StartTests |
| privacy: לא עכשיו, or Back | to "who is watching"; nobody is let in | same | same | ConsentTests, StartTests |
| privacy: הצהרת הפרטיות המלאה | the full statement; Back returns here | same | same | ConsentTests, StartTests |
| settings, אודות, פרטיות: לבטל את ההסכמה שלי | asks first; the profile closes until a new consent | kept on this TV, sent later | a grown person's own profile | ConsentTests |
| server down: לנסות שוב, כתובת אחרת | try again | same | all | ScreenTests |

## The game, windows over a film

| Button | Does | Off | Who | Test |
|---|---|---|---|---|
| the game: choices, מוכנים, לצפות ביחד, עוד סיבוב, long press for a trailer | a fast second press does nothing | not reached | shared | GameTests, ThirdScreenTests |
| "where were we", recap, English or wait, extra library off | their own lines; Back closes | do not appear | all | WhereTests, PagesTests, NextScreenTests, ThirdScreenTests |
| auto-off times, להאריך | set, extend | same | all | FourthScreenTests, AutoOffTests |
| עוד צופים? | go on, or stop | same | all | FourthScreenTests |
| loading: לבטל | leaves the film | same | all | LoadingGuardTests, ThirdScreenTests |

## Not there yet

- Spec 4.5 also has "watch together" in the long-press menu, and 4.1 "לא ראיתי את זה" for one member of a shared
  profile: the server has no address for either.
- A title in the lines of the search page, on the game's result and on the safe home has no long press.

## The player

All of it is on the TV and in Jellyfin: our service off or slow changes only the reports. The same for every profile,
"Panel" keys: Back goes one step back, to the button that opened it.

| Button | Does | Off, slow or failing | Test |
|---|---|---|---|
| nothing open: OK | pauses and opens the controls; also a film that is still loading | - | PlayerTests |
| nothing open: up, down, menu | opens the controls, the film runs on; they go after 6 s | - | PlayerTests |
| nothing open: left, right, once | 10 s; quick presses are added up and loaded once. In a pause the film stays in it | a length not known yet never means "to the beginning" | PlayerTests |
| left or right held, also on the time bar | search: OK plays from there, Back returns, 6 s without a key plays | a release that got lost does not leave the film standing | PlayerTests, PlayerScreenTests |
| nothing open: digits | "jump to a time"; past the end is refused with the length | - | PlayerTests, PlayerScreenTests |
| nothing open: Back | leaves the player, the place is kept | - | PlayerTests, code (upstream) |
| play, pause, forward, back, stop keys | work with anything open; in a search play starts from the chosen point | - | PlayerTests |
| any key while a film or the next episode loads | nothing, except Back and stop, which leave | loading: "לבטל", and by itself after 90 s | code, LoadingGuardTests |
| "דלג" on a recap, opening or credits: OK, Back | skips; sends the offer away. Looks like a chosen button of ours | does not appear without Jellyfin's marks | code; the look by hand |
| הפרק הקודם, הפרק הבא | plays it; an empty side for a film and at the ends | the sides stay empty when Jellyfin does not answer | PlayerScreenTests |
| כתוביות: a language, without, שפות נוספות | changes at once; "נבחר" is whole, the technical words give way | a language that has to be burned in loads the film again at the same place | PlayerScreenTests |
| להקדים, לעכב, לסנכרן תוך כדי צפייה | 0.1 s a press; live: OK keeps, Back undoes and returns to that line. On leaving, the timing is reported | the report is kept on the TV and says so, never "sent" | PlayerTests, PlayerScreenTests |
| מראה: + and − for the size, up and down for the place, font, colour, background; להזיז ולהגדיל | on the film, kept for the person on this TV; holding OK goes on | - | PlayerTests, PlayerScreenTests |
| לדווח על בעיה בכתוביות, דיווח | of the moment it was opened; the film waits and goes on | kept on the TV | PlayerTests, ReportsTests |
| איכות וקול | loads once from the same place. Quality stays for the next films on this TV | - | PlayerScreenTests |
| כיבוי אוטומטי | the auto-off window | same | FourthScreenTests |
| נתונים | on and off, stays on; only what is known has a line | - | PlayerScreenTests, PlayerDataTests |
| the card after an episode: להתחיל עכשיו, לא עכשיו | starts once; the count stands under another window and when the app is away | no countdown when that is off in settings, without Hebrew, or when an episode is missing | NextEpisodeCardTests, NextEpisodeRuleTests, PlayerControllerTests |

"כתוביות סונכרנו" appears only when the file is played as it is, and a text track was seen running after it was read
again. It says that the lines follow the film's clock, not that the file was right.
