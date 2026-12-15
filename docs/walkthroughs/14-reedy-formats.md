# 14. Run a Reedy Race of Champions meeting (Open and Invitational)

The Reedy International Race of Champions is two competitions in each class: the **Open** (qualify, then bump-up mains with a double A main) and the **Invitational** (heats only, no mains). RCTC sets up both from built-in starting points. The rules were taken from the Reedy site, and a few details are not published there (how the main grids are drawn, how the two A mains combine); those are marked in the scoring references document in the repository. Check them against your own rule sheet before race day.

Who can do it: an **admin** sets up the formats and the plan; a **race director** runs the day.

## Reedy Open

1. **Scoring system.** In the format editor, choose the built-in race scoring system **Reedy open (from the Reedy site)**. It counts the best 2 qualifying rounds, fills mains from the top with 8 cars, and runs the A main twice (the double A main) with both legs counting. A tie on points goes to the better place in the second A main.
2. **Format.** Use a **Bump Up** format with 4 qualifying rounds, 5 minute heats, up to 11 cars per heat, a grid of 8 with 2 bump places and 10 minute mains. Picking the scoring system fills the best-2, the 2 A legs and the tie-break for you.
3. **Plan the day.** In the day planner add a qualifying span and a finals span, and put the class in a group in each (see [setting-up-a-day.md](../setting-up-a-day.md)). Optionally add a seeded practice span first and seed qualifying from it.
4. **Run it.** Qualifying runs round by round and the lower mains run first. The A main runs as two legs (see "A final in legs" in [race-types.md](../race-types.md)); the class result adds both legs, and the second leg breaks a tie.

## Reedy Invitational

1. **Format template.** In Admin, Race formats, start the class from the built-in template **Reedy invitational (heats only)**: 6 rounds of 5 minutes, up to 10 cars a heat, the best 5 rounds count, and the result is the place in each round (lowest total wins). It is **heats only**: the class makes no finals.
2. **Rotating heats.** The template turns on *rotate heats*. Round 1 is the usual seeded draw. Every later round is planned when you generate the run order so each driver meets as many different rivals as the heat size allows, and the grids are set then too (nobody starts at the back every round). The plan never depends on results, so regenerating gives the same heats. A finished heat does not set the next round's grid.
3. **Plan the day.** Add a qualifying span, put the 4WD and 2WD classes in their own groups (leave *race together* off, since the classes never share a heat) and add **no finals span**. The planner does not ask for one, and the "Classes by span" grid does not flag the class.
4. **Run it.** Generate the run order and check the heats on the review screen before confirming. Race control runs each round as normal.
5. **Result.** The class's qualifying standings are its result. Ties on points go to the most 1sts among the counting rounds, then the most 2nds, and so on, then the fastest counting round (most laps, then least time). The throw-out round never breaks a tie. The 4WD and 2WD classes are scored alone, not added together.

## Switching the pieces on yourself

The Invitational template already carries its settings. To use them on your own format:

- **Rotate heats each round**: Admin, Experimental, switch on *Rotate heats each round*. The format's qualifying settings then show a tick of the same name (Bump Up and Points Finals formats).
- **Most-1sts tie-break**: switch on *Most 1sts tie-break* the same way. The format's qualifying settings then show *Tie on points: most 1sts, then 2nds, then fastest round*.
- **Heats only** is in the template; it has no tick on screen yet.

## Checklist before the day

- The class is on the right format (Open: Bump Up with the Reedy scoring system; Invitational: the heats-only template).
- Invitational classes have a qualifying span and no finals span.
- The review screen shows the rotated heats in round 1; later rounds are fixed when you press Generate.

---

[← 13. Fix a missed lap](13-split-a-lap.md) · [All walkthroughs](../walkthroughs.md) · [15. Let an outside tool use RCTC →](15-outside-tools.md)
