# Design Principles

Living document, owned by UX. Target screens: [Zielbild-Canvas](https://claude.ai/artifact/439VSZc5gZXpfz27YXvF7T).

1. **One decision at a time.** One photo, one choice: Trash, Treasure or Later. No grids to sort, no settings to tune first.
2. **Nothing gets lost by accident.** Every decision can be undone. Photos only go to the phone's trash at the end of a round, after the user confirms, and stay restorable there for 30 days. Treasures are never part of a trash request.
3. **Honest words.** "Trash" is Trashure's pile, "Papierkorb"/"trash" is the phone's. The app never says "delete" for moving to the trash.
4. **The system dialog is the only permission target.** Every permission request, including re-requests after denial and extending Partial Access, shows the system dialog. Never the settings start page.
5. **Small rounds, visible progress.** A round can end at any time; progress is kept and shown.
6. **Accessible by default.** Touch targets of at least 48 dp, text contrast of at least 4.5:1, every action reachable without gestures and announced by TalkBack.
7. **Private by design.** Photos and anything derived from them never leave the device.
