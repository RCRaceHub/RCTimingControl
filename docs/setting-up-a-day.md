# Setting up a day

With the **Day planner** switched on (admin menu, **Experimental**), an event has a **Plan the day** button. This guide shows the usual ways to lay a day out, with an example of each. The screen itself is explained step by step in the [user manual](user-manual.md#experimental-features). Everything here works without RaceHub; what RaceHub adds is at the end.

A day is a row of **spans**, in running order: free practice, seeded practice, qualifying, finals, a one-off race and breaks. Each span can hold **class groups**: classes that share one set of rules. Setting up a day is two steps. First lay out the spans and give each a target time. Then put the classes into groups and set the rules for each group. Save the plan, then press **Generate heats and finals** and race control runs the day from the run order.

## One class, one rule set, qualifying then finals

The simplest day.

1. Add a **Qualifying** span and a **Finals** span.
2. In each, press **Add class group**, tick the class and press **Set the rules**. Use the same rules for both if you like, or give the finals their own.
3. Save, set the most cars in a heat and generate.

The **Classes by span** grid under the spans shows the class against both spans. A class that qualifying or finals leaves out is marked **Needs a group**, and the plan lists it under **Still to do** until you place it.

## Several groups with different rules

Say 2WD and 4WD race on one rule set, and e-buggy races on its own with longer heats.

1. In the qualifying span add two groups, for example "2WD and 4WD" and "E-buggy". Tick 2WD and 4WD in the first and e-buggy in the second.
2. Set each group's rules. E-buggy can have its own heat length, start type and scoring, and its own finals style in the finals span.
3. Do the same in the finals span.

By default each class in a group still races its own heats and has its own result; the group only shares rules. Tick **Race these classes together** to mix them into shared heats (a driver entered in two classes of a mixed group is refused).

A class is in one group per span. Choosing another group in the **Classes by span** grid moves it. A class has one set of rules, so keep the rules the same for it in every span it appears in; a plan that gives one class different rules in two spans is listed under **Still to do** and heats are not made from it.

**Interlaced or one after the other.** For a span with several groups, **Heat order** chooses whether round 1 of every group runs before round 2 of any (**Interlaced**), or one group runs all its rounds before the next starts (**One group after the other**). Finals spans have the same switch.

## Practice

- **Free practice** is time on the track. It makes no heats and nothing is scored.
- **Seeded practice** makes timed practice heats for every class. It can have its own **Practice heat length** and **Practice start**, so a three minute rolling practice can sit in front of five minute staggered qualifying. Left on **Class rules**, it uses the group's rules. To seed qualifying from practice, wait until every practice heat has finished, then press **Seed qualifying from practice** under **Make the heats**. The qualifying heats that have not been called are dealt again by practice result, so the quickest drivers are spread across the heats, and each driver's car number and grid place follow the new heat. What counts as quickest is the event's **practice ranking**, the same one the practice board uses: fastest lap, or the best 2 or 3 laps in a row. Drivers with no practice time keep their place in the old seeding, so pressing it twice changes nothing. A day can hold free practice as well: it makes no heats and does not get in the way. The button does nothing on its own, leaves qualifying rounds that have already been run alone, and is refused once a qualifying heat has been called or while a practice heat is still running. Without it, qualifying is seeded from the championship standing where the event has a championship (drivers with no points at the bottom), otherwise as entered.

## Breaks and a one-off race

Add a **Break** for lunch or a track repair: it only takes time, so the estimated end of the day moves. Add a **One-off race** last for a single extra race at the end of the day, as a plain heat or final.

## A span's target time

A span's window is a target. The day's times are estimates: real heats stretch or shrink a span, and the **Day plan** panel in race control shows how far ahead or behind the plan the day is. Drag a block's edge in the bar at the top of the planner, or type the minutes.

## Carry straight on, or wait for me

Each span has **When this span ends**. **Carry straight on** starts the next span after the usual gap with no one pressing anything. **Wait for me** holds auto run when the span's last heat ends, and race control shows a **Confirm** button named after the next span. Use it where you want to check line-ups first, typically before the finals.

## More than one day

Press **Add day** for each further day: an event has one plan per day, each with its own start time and spans. Generate makes the heats for the whole plan. Whether a later day counts earlier days' results is stored on each span, but there is no switch for it on the screen yet, so a later day starts fresh.

## From a template or from blank

A new event starts blank. To start from a day you have used before, save a finished plan from **Day templates** in the admin menu with **Save as template**, then apply it to another event. A template is a copy: it keeps days, spans, groups, rounds and rules, holds its classes by racing class, and leaves out classes the new event does not enter. Changing or deleting a template never alters plans already made from it, and changing a plan never alters the template.

## Without RaceHub, and with it

Nothing here needs RaceHub. Entries come from a CSV or walk-ins, classes and templates are local, and the whole planner works on the venue network alone.

With RaceHub connected, a RaceHub format can be linked to a day template once for the club, and an import then offers that template as the event's plan while the event has none. An import never changes a plan that already exists, except that a class the import adds is put into the plan group of the same name that the template holds it in, in each span where the template has one. A class already in a group is never moved, and a class the template does not cover is left in the planner's "needs a group" list for you to place. A CSV import has no template link, so its new classes are placed by hand.
