# Setting up a day

Every event has a **Plan the day** button. This guide shows the usual ways to lay a day out, with an example of each. The screen itself is explained step by step in the [user manual](user-manual.md#the-day-planner). Everything here works without RaceHub; what RaceHub adds is at the end.

A day is a row of **spans**, in running order: practice (free, timed or seeded), qualifying, finals, a one-off race and breaks. Each span can hold **class groups**: classes that race in it together. Setting up a day is two steps. First lay out the spans and give each a target time. Then put the classes into groups. A class has one race format for the event, and each span shows and edits only the part of it that applies: a qualifying span shows how qualifying runs, a finals span how the finals run, and a practice span shows none. Save the plan, then press **Review and generate**. A review shows, span by span, the heats that will be made and how many cars are in each, and flags anything worth a look (a group with no class, a class with no confirmed driver, a heat with very few cars). Each heat lists its drivers in car order: drag a driver to another heat of the same group, or pick a heat in the **Move to…** box beside them, to even the heats up before they are made. A heat you empty is left out, and a group you do not touch is dealt as usual. Nothing is made until you confirm there, and race control then runs the day from the run order.

![The review: each heat lists its drivers, with Move to… beside each](images/day-planner-review.png)

## One class, one rule set, qualifying then finals

The simplest day.

![The day planner with a timeline of spans](images/day-planner.png)

1. Add a **Qualifying** span and a **Finals** span.
2. In each, press **Add class group** and tick the class. The span shows the class's qualifying or finals settings to change.
3. Save and generate. Heats are as big as each class's **Max cars per heat** (a format setting), unless you type a number in **Most cars in a heat**.

The **Classes by span** grid under the spans shows the class against both spans. In a qualifying or finals cell a line under the group shows the class's format for that span, such as "Bump-up · 3 heats of 5 min". A class that no qualifying span, or no finals span, holds is marked **Needs a group** (a class on a heats-only format, such as the built-in **Reedy invitational (heats only)** template, has no finals and is never flagged for a finals span); a class needs one of each, not one on every day, and the plan lists it under **Still to do** until you place it.

## Several groups with different formats

Say 2WD and 4WD race on one format, and e-buggy races on its own with longer heats.

1. In the qualifying span add two groups, for example "2WD and 4WD" and "E-buggy". Tick 2WD and 4WD in the first and e-buggy in the second.
2. Open each class's settings in the span. E-buggy can have its own heat length, start type and scoring, and its own finals style in the finals span. Classes in a group that share a format show one set of settings; a class that differs shows its own under its name. To change a class's format type (Timed, Bump Up, Points Finals, Shikabane), pick it in the **Format** box and say whether to start from the new format's settings or keep the ones both formats share. Changes are saved with the plan and change the class's event format, not the template it started from.
3. Do the same in the finals span.

By default each class in a group still races its own heats and has its own result; the group only shares rules. Tick **Race these classes together** to mix them into shared heats (a driver entered in two classes of a mixed group is refused).

A class is in one group per span. Choosing another group in the **Classes by span** grid moves it. A class has one set of rules, so keep the rules the same for it in every span it appears in; a plan that gives one class different rules in two spans is listed under **Still to do** and heats are not made from it.

**Heat order.** For a span with several groups, one group runs all its rounds before the next starts. Interlacing the groups' heats is not offered.

**The run order in race control.** Race control's run order groups the heats under their span's name, for every day of a meeting. Where a meeting moves from one day to the next, a bar across the list reads "End of day 1 · Start of day 2". A heading above each span's heats, with a line under it before the next span (including the move from qualifying to finals), shows where one span ends and the next begins.

![The bar across the run order between the last heat of day 1 and the first of day 2](images/run-order-day-end.png)

![Race control's run order with each span's heats under its name](images/run-order-spans.png)

## Practice

![A practice span opened in place in the timeline, with its Practice type](images/day-planner-practice-span.png)

A practice span has one button, **Practice**, and its **Practice type** chooses what it is:

- **Free practice** is time on the track to run the car and set it up. It makes no heats and nothing is scored. On the day, when the plan reaches it, race control's **Day plan** box shows **Start practice session**. It opens an open practice session (the same as under **Practice**) and takes you to it. The clock never stops practice by itself: once the span's planned end passes while practice is still running, the Day plan box shows a warning that the time is up. When you are ready, press **Back to the run order** on the session page: it stops the practice and returns to race control, and the day moves on to the next span. A race that starts stops practice by itself, and the day moves on if a later span has already started a race.
- **Timed practice** makes timed practice heats with the drivers in them, like seeded practice. The results are kept, but they are not used to seed qualifying.
- **Seeded practice** makes timed practice heats for every class whose results seed qualifying. Timed and seeded practice can have their own **Practice heat length** and **Practice start**, so a three minute rolling practice can sit in front of five minute staggered qualifying. Left on **Class rules**, it uses the group's rules. To seed qualifying from practice, wait until every practice heat has finished, then press **Seed qualifying from practice** under **Make the heats**. The qualifying heats that have not been called are dealt again by practice result, so the quickest drivers are spread across the heats, and each driver's car number and grid place follow the new heat. What counts as quickest is the event's **practice ranking**, the same one the practice board uses: fastest lap, or the best 2 or 3 laps in a row. Drivers with no practice time keep their place in the old seeding, so pressing it twice changes nothing. A day can hold free practice as well: it makes no heats and does not get in the way. The button does nothing on its own, leaves qualifying rounds that have already been run alone, and is refused once a qualifying heat has been called or while a practice heat is still running. Without it, qualifying is seeded from the championship standing where the event has a championship (drivers with no points at the bottom), otherwise as entered.

## Breaks and a one-off race

Add a **Break** for lunch or a track repair: it only takes time, so the estimated end of the day moves. Add a **One-off race** last for a single extra race at the end of the day, as a plain heat or final.

## A span's target time

A span's window is a target. The day's times are estimates: real heats stretch or shrink a span, and the **Day plan** panel in race control shows how far ahead or behind the plan the day is. The day is a timeline down the page, each span a block as tall as its window that says what is in it. Click a block to open its settings: the block grows downward to hold them and the spans below move down, so you stay in the timeline. One span is open at a time, and on a narrow window the others fold to one line meanwhile. Close it with **Close** or the Escape key. Drag a block's bottom edge to change its window (the open block has no edge; type the minutes in its Window box).

**Estimate a span's length.** Open a qualifying, finals, practice or one-off span and press **Estimate**. It works out how long the span needs from the confirmed entries of its classes and their formats, and shows the working under the button, for example "14 entries, 3 heats a round × 3 rounds × 5 min = 45 min", with the gaps between races added. A qualifying span runs each class's own **Qualifying Heats** from its format (so the estimate and the heats made agree); a finals span has no Rounds box either (its finals come from the format). The group's Rounds box shows only for practice and one-off race spans, or qualifying classes whose format has no qualifying heats (for classes racing together, only when none of them has any). Heats per round come from the class's **Max cars per heat** (in its format's Qualifying settings, 6 unless you change it), with the same split the heat maker uses. Finals come from the format: Bump Up the entries over the grid size and its rounds of finals, Points Finals its finals (or cars per final) and the A final's extra legs, Shikabane its mains, Timed its one race. **Apply** puts the suggestion in the span's window; nothing changes until you do. When the window already matches the suggestion (after Apply, or once Auto has set it) there is nothing to apply and the panel says so; change the window or press Estimate again for a new suggestion. It uses the plan as it is on screen, saved or not. Free practice and breaks have no estimate, since they last as long as you say. Tick **Auto** to keep a span's length up to date: it takes the suggestion now, and each time the planner opens it is worked out again, so a change in entries changes the window (save the plan to keep it). A span with no entries in its classes is left alone.

On a meeting of two or more days, the **Meeting overview** above the day buttons shows every day side by side (**By day**) or one row per class with what it does on each day (**By class**). Click any block to jump to it.

## Carry straight on, or wait for me

Each span (except free practice) has a **Gap between races** in minutes, 2 unless you change it: the pause between one race finishing and the next starting, for example 5 minutes between finals. Auto run waits that long before each race of the span, the Auto run panel says so, and the estimates and the day's progress allow for it. It starts from the formats: adding a class to a span, or changing a class's format there, sets the span's gap from its classes' formats: a finals span takes the longest **Gap between finals** among them, any other span the longest **Gap between qualifying races** (format settings, 120 seconds by default; a timed format has none). You can then change it for that span. It is set per span, so qualifying and finals can differ; the gap in the Auto run panel applies only to races made without a plan.

Each span has **When this span ends**. **Carry straight on** starts the next span after the usual gap with no one pressing anything. **Wait for me** holds auto run when the span's last heat ends, and race control shows a **Confirm** button named after the next span. Use it where you want to check line-ups first, typically before the finals.

## More than one day

Press **Add day** for each further day: an event has one plan per day, each with its own start time and spans. Generate makes the heats for the whole plan.

A class has one result, however many days it takes. Its practice, its qualifying rounds and its finals all count together, so the next day picks up where the class left off. Put the class in a span on each day it runs, for example qualifying on both days, or finals started on day 1 and finished on day 2.

**One set of finals per class.** A class's finals are made once, even when you put the class in finals spans on more than one day. They run in order, the lowest final first, and fill the first finals span until its time is used up, then carry on in the next one. Once a class has finished its finals it is done: you cannot give it a second set on another day. Different classes can have their finals on different days, such as 2WD on Saturday and 4WD on Sunday.
