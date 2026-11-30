package dev.monkeypatch.rctiming.persistence;

/**
 * A {@link CreatedAt} entity whose {@code created_at} column is written on insert and never changed by an update, so
 * {@link JooqRepository#save} leaves it out of an update. Entities that implement plain {@link CreatedAt} still have it
 * written on every save.
 */
public interface InsertOnlyCreatedAt extends CreatedAt {
}
