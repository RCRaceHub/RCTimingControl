package dev.monkeypatch.rctiming.domain.sponsor;

/**
 * What an event's sponsor and an overlay theme's sponsor share: an id, a name and the address of the logo (null
 * without one). It lets the admin controllers and the sponsor DTO treat both kinds alike.
 */
public interface Sponsor {

    Long getId();

    String getName();

    String getLogoUrl();
}
