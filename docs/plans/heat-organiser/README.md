# Visual heat organiser

Tracker #1115. A board of heat columns with draggable driver cards, beside the existing table view, behind the `heatBoard` experiment switch (off by default).

![Board wireframe](wireframe-board.png)

Decisions so far: moves are staged in a draft bar and applied with Apply, with undo and redo. The wireframe is a sketch, not final.

## Balance and clash warnings (wireframes, not built)

![Balance and clash wireframes](wireframe-balance-clash.png)

- **Balance (#1117):** a Balance button on the board opens a small dialog (even up sizes only, or snake by earlier results), skipping locked drivers and heats, and fills the draft bar so it can be undone or discarded before Apply.
- **Clash warnings (#1120):** two drivers in one heat whose primary or secondary transponder numbers match get a red card and a count in the heat header and draft bar. Apply still works.
