package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.persistence.Identified;
import dev.monkeypatch.rctiming.domain.format.StartType;

/**
 * A typed stretch of a {@link DayPlan} (table {@code day_spans}, #870). {@code windowMinutes} is the target length,
 * a window that the contents may stretch or shrink. {@code interlaced} chooses between alternating the class
 * groups' heats each round and running one group after the other; {@code autoAdvance} chooses between carrying on
 * into the next span by itself and waiting for the director; {@code countEarlierDays} is kept but nothing reads it:
 * a class's results always carry across the days it runs, as one result. A practice span can also set
 * {@code heatMinutes} and {@code startType}, the length and start of its heats in place of the class's format;
 * null keeps the class's own. {@code seedsQualifying} is read only for a seeded practice span: true means its results
 * seed the qualifying heats, false makes it a timed practice whose results are kept but not used.
 */
public class DaySpan implements Identified {

    private Long id;
    private Long dayPlanId;
    private Integer position;
    private SpanType spanType;
    private String name;
    private Integer windowMinutes;
    private Integer gapSeconds;
    private boolean interlaced;
    private boolean autoAdvance;
    private boolean countEarlierDays;
    private Integer heatMinutes;
    private StartType startType;
    private boolean seedsQualifying = true;
    private boolean autoLength;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getDayPlanId() { return dayPlanId; }
    public void setDayPlanId(Long dayPlanId) { this.dayPlanId = dayPlanId; }

    public Integer getPosition() { return position; }
    public void setPosition(Integer position) { this.position = position; }

    public SpanType getSpanType() { return spanType; }
    public void setSpanType(SpanType spanType) { this.spanType = spanType; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public Integer getWindowMinutes() { return windowMinutes; }
    public void setWindowMinutes(Integer windowMinutes) { this.windowMinutes = windowMinutes; }

    public Integer getGapSeconds() { return gapSeconds; }
    public void setGapSeconds(Integer gapSeconds) { this.gapSeconds = gapSeconds; }

    public boolean isInterlaced() { return interlaced; }
    public void setInterlaced(boolean interlaced) { this.interlaced = interlaced; }

    public boolean isAutoAdvance() { return autoAdvance; }
    public void setAutoAdvance(boolean autoAdvance) { this.autoAdvance = autoAdvance; }

    public boolean isCountEarlierDays() { return countEarlierDays; }
    public void setCountEarlierDays(boolean countEarlierDays) { this.countEarlierDays = countEarlierDays; }

    public Integer getHeatMinutes() { return heatMinutes; }
    public void setHeatMinutes(Integer heatMinutes) { this.heatMinutes = heatMinutes; }

    public StartType getStartType() { return startType; }
    public void setStartType(StartType startType) { this.startType = startType; }

    public boolean isSeedsQualifying() { return seedsQualifying; }
    public void setSeedsQualifying(boolean seedsQualifying) { this.seedsQualifying = seedsQualifying; }
    public boolean isAutoLength() { return autoLength; }
    public void setAutoLength(boolean autoLength) { this.autoLength = autoLength; }
}
