package dev.monkeypatch.rctiming.domain.dayplan;

/**
 * A typed stretch of a {@link DayPlan} (table {@code day_spans}, #870). {@code windowMinutes} is the target length,
 * a window that the contents may stretch or shrink. {@code interlaced} chooses between alternating the class
 * groups' heats each round and running one group after the other; {@code autoAdvance} chooses between carrying on
 * into the next span by itself and waiting for the director; {@code countEarlierDays} lets a multi-day event seed
 * this span from earlier days' results.
 */
public class DaySpan {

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
}
