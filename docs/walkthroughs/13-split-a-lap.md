# 13. Fix a missed lap: split a lap

The decoder sometimes misses a car at the line, for example a flat transponder battery or a car that crossed wide. The car's next lap is then about twice as long as usual and the heat shows one lap too few. This walkthrough puts the lap back, on a finished heat, with Mel Hall's car 4 at Wyvern RC Club.

Who can do it: a **race director** or **admin**. The timed result is never edited. The split is saved as a correction with your name and a reason, and the result, positions, points and anything sent to RaceHub are worked out again. How it counts is in [scoring.md](../scoring.md#splitting-a-missed-lap).

Do this **before the next round starts**. Once a later round has started, the earlier rounds are locked, because that round's grids were seeded from them (see step 5).

## 1. Open the lap review

When a heat has finished, its result shows in race control. Press **Review laps** above the result. The page lists every car's laps. If a lap looks like a missed crossing, a banner says so and the lap is highlighted, with the suggested split time.

![The lap review of a heat, with lap 6 of car 4 highlighted](../images/lap-split-review.png)

A lap is flagged when it is about twice the car's own usual lap while the other cars ran normally. A crash or caution that slowed everybody is not flagged. Cars with a flagged lap are listed first.

## 2. Check the lap, then press Split

Lap 6 took 41.900 and car 4's usual lap is 20.900, so the car almost certainly crossed the line once unseen. If you have video or a marshal saw it, check it now. Press **Split…** on that lap. You can press it on any lap, flagged or not.

## 3. Set where the missing crossing was

The split box starts at the suggestion, which is the middle of the lap. The bar shows the two new laps, **Lap A** and **Lap B**. Drag the slider or type a time in seconds to move the split if you know the car stopped or crashed in one half. Write a **reason**; it is saved in the audit log with your name.

![The split box with the lap cut in two at 20.950](../images/lap-split-dialog.png)

The box says what will change: the car goes from 8 laps to 9, and the result is worked out again. The car's total time does not change.

## 4. Press Split lap

The lap review shows lap 6 as two laps marked **Split, part 1** and **part 2: estimated time**. The car has 9 laps, the banner is gone, and the heat's result, the positions, the championship points and the results for RaceHub (if you send them) have been updated.

![The lap review after the split: laps 6 and 7 are the two parts, and the car has 9 laps](../images/lap-split-done.png)

Two things to know:

- The two new laps are estimates, so they **do not count for best lap**.
- A lap can be split once, and there is no undo for a split yet. If you split the wrong lap, take the extra lap off with a marshal lap adjustment of minus one, and tell the other officials why.

## 5. If a later round has started

Press **Review laps** and a notice says the round is locked. A race director cannot split here. An admin can, after ticking the box that confirms they know the later round has started. Heats of that later round that have not started are set up again from the corrected result; heats already started are left alone. The change is still audit-logged and the heat's result and points are still corrected.

## Works without RaceHub

Splitting needs no RaceHub. If you send results to RaceHub, the corrected results are queued to go again; if you do not, nothing else happens.

---

[← 12. Set up a meeting under BRCA, ROAR or EFRA rules](12-rule-sets.md) · [All walkthroughs](../walkthroughs.md)
