-- Which round of finals a race belongs to, for a class that runs its finals more than once (#865). Null for every
-- race that is not one of several rounds of finals, so existing events are unchanged.
ALTER TABLE races ADD COLUMN finals_round INTEGER CHECK (finals_round >= 1);
