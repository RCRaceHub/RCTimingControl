# 12. Set up a meeting under BRCA, ROAR or EFRA rules

Part of the [walkthroughs](../walkthroughs.md), which follow one imaginary club through a race day on the demo data.

Wyvern RC Club wants its next meeting scored the way a national body scores it. This walkthrough picks the rules, sets up the format and the championship, and ends with a checklist to run through before the day. What each setting does is in [Scoring](../scoring.md); where each number comes from is in `scoring-references.md` in the repository.

**You need:** an administrator account, the event already created with its classes and entries ([walkthrough 2](2-entries-and-walk-ins.md)), and a day or two before the meeting, because some settings are read when the rounds are generated and cannot be changed after.

## 1. Pick the rule set

| You want | Format type | Scoring system | What it does |
|---|---|---|---|
| **BRCA** 1/10 off-road | Points Finals | BRCA 1/10 off-road | Round winner scores 0, best 2 rounds count, 10 cars a final filled from the top, the A final in 3 legs of 1, 2, 3 with the best 2 counting |
| **ROAR** electric | **Bump Up** (two bump-ups) | ROAR electric | Round winner scores 0, best 2 rounds count; D, C and B run once, the bump-ups settle into the A, then the A runs 3 legs scored 0, 2, 3 with the best 2 counting; the winner of legs 1 and 2 sits out leg 3 |
| **Reedy** Open (off-road) | **Bump Up** (two bump-ups, grid size 8) | Reedy open (from the Reedy site) | Best 2 of 4 qualifying rounds count; D down to B run once, the bump-ups settle into the A, then the A runs 2 legs (the double A main), both counting, a tie going to the better place in leg 2 |
| **EFRA** electric | Points Finals | EFRA electric (from spec) | Round winner scores 0, best 3 of 5 rounds count, no bump-ups, 3 legs of 1, 2, 3 with the best 2 counting |

The EFRA qualifying settings and both series scales come from the club's own spec rather than a published rule, and their names say so. The legs follow the EFRA Handbook 2026, Appendix 3.

## 2. Look at the scoring systems

Open **Admin → Racing setup → Scoring systems**. The built-in systems are listed and locked. To change one, clone it and edit your copy.

![The built-in scoring systems](../images/rules-scoring-systems.png)

## 3. Make the format

Open **Admin → Racing setup → Formats** and add a format (or edit one). Choose the **Format type** from the table above. Then open the **Class** part of the editor and pick the **Scoring system**. Choosing one fills the scoring options below it.

![A Bump Up format set from the ROAR electric system: the Class part](../images/rules-format-roar-class.png)

Then check the **Qualifying** and **Finals** parts. These are yours to set, because a system does not know your track:

- **Qualifying heats**: BRCA 4 rounds, ROAR 3 or 4, EFRA 5.
- **Heat duration** and **Max cars per heat**: 10 is usual.
- On a Bump Up format, **Grid Size** 10 and **Bump Spots** 2 for ROAR, and **A final legs** 3 (the sit-out rule needs 3).
- On a Bump Up format, **How are finals run?** says **Only the A final more than once**. Legs and rounds of finals
  cannot be used together.

![The Finals part of the ROAR format: grid, bump spots and A final legs](../images/rules-format-roar-finals.png)

A Points Finals format set from EFRA looks like this:

![A Points Finals format set from the EFRA electric system](../images/rules-format-efra-class.png)

If you change a scoring option by hand afterwards, the format stops following the system and the picker shows **Set by hand**. That is allowed, and it is the quickest way to run a variation.

## 4. Give the format to the classes

Put the format on each class of the event. On the event's **Classes** tab, **Add Class** asks for the format, and **Change Format** swaps it later (before races are generated for the class). If the entries come from RaceHub, you can link the club's race format to this one under **Admin → RaceHub → Classes and formats → Race formats**, so imported classes start on it ([walkthrough 11](11-racehub.md)). A class takes a copy of the format when it is added, so editing the format or the system later does not change a class already set up.

## 5. Set the event's finals in legs

In race control, the status bar has a **Finals in legs** setting: **The A final only** (the default) or **Every final**.

- BRCA and ROAR: leave it on **The A final only**.
- EFRA: choose **Every final**, because the handbook runs every final in three legs.

Choose it **before** you generate the rounds. Finals that already exist keep their legs.

## 6. Set up the championship

Open the championship's **Config** tab and apply a championship scoring system: **BRCA 1/10 off-road** (130 down to 1, one TQ point, best 4 of 6), **ROAR electric (series scale from spec)** or **EFRA GP (series scale from spec)**. Set **Best X of Y** to the number of rounds your series counts, because the built-in ROAR and EFRA systems count every round. A championship takes a copy of the values.

## 7. Generate the rounds and check them

Generate the rounds as usual (or **Review and generate** from the [day plan](../setting-up-a-day.md)). Then look at the run order:

- A final in legs shows as **A Final**, **A Final, Leg 2**, **A Final, Leg 3**.
- On a Bump Up format the lower finals run first, and the bump-ups appear in the A final's grid when each lower final finishes. Legs 2 and 3 copy that grid.

## 8. On the day

- When the winner of legs 1 and 2 of a ROAR A final is the same driver, that driver is taken off leg 3's grid as leg 2 finishes, and scores the did-not-run points. It is written to the audit log. It only happens while leg 3 has not been called.
- Round winners score 0 under ROAR and EFRA and BRCA qualifying, so a total of 0 and 2 is a good qualifying score.
- Race control, the boards and the printouts show the combined result of the legs, with each leg's points and the legs that did not count struck through.

## Checklist before the meeting

- [ ] The format type matches the rule set (ROAR is **Bump Up**; BRCA and EFRA are **Points Finals**).
- [ ] **Scoring system** is picked on the **Class** part, and does not say **Set by hand** unless you meant it.
- [ ] Qualifying heats, heat length and cars per heat are set for each class.
- [ ] The A final legs and how many count are right (3 and 2 for all three rule sets).
- [ ] On a Bump Up format, **How are finals run?** says what you mean to run.
- [ ] Every class of the event has the format.
- [ ] **Finals in legs** is set (every final for EFRA), **before** generating rounds.
- [ ] The championship has its scoring system and the right **Best X of Y**.
- [ ] Rounds are generated and the run order shows the legs.
- [ ] You have checked the numbers marked "from spec" against your own rule book.

---

[← 11. Connect to RaceHub](11-racehub.md) · [All walkthroughs](../walkthroughs.md)
