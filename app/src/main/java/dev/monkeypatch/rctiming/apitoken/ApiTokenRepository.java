package dev.monkeypatch.rctiming.apitoken;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.ApiTokensRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static dev.monkeypatch.rctiming.jooq.generated.tables.ApiTokens.API_TOKENS;

/** Repository for {@link ApiToken} ({@code api_tokens}). */
@Repository
public class ApiTokenRepository extends JooqRepository<ApiToken, ApiTokensRecord> {

    private static final ApiTokenMapper MAPPER = Mappers.getMapper(ApiTokenMapper.class);

    public ApiTokenRepository(DSLContext dsl) {
        super(dsl, API_TOKENS, API_TOKENS.ID);
    }

    @Override
    protected ApiToken toEntity(ApiTokensRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(ApiToken token, ApiTokensRecord r) {
        MAPPER.toRecord(token, r);
    }

    /** Finds a token by the hash of its value; a revoked or expired one is returned too, the caller checks. */
    public Optional<ApiToken> findByTokenHash(String tokenHash) {
        return findOne(API_TOKENS.TOKEN_HASH.eq(tokenHash));
    }

    /** Every token, newest first, revoked ones included. */
    public List<ApiToken> findAllNewestFirst() {
        return findWhere(DSL.trueCondition(), API_TOKENS.ID.desc());
    }

    /** Records a use in a single statement, so a request never has to load and save the token. A short write transaction. */
    @Transactional
    public void touchLastUsed(Long id, Instant at) {
        dsl.update(API_TOKENS).set(API_TOKENS.LAST_USED_AT, at).where(API_TOKENS.ID.eq(id)).execute();
    }
}
