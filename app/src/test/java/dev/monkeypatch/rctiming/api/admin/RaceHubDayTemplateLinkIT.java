package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.AbstractIntegrationTest;
import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.daytemplate.DayTemplate;
import dev.monkeypatch.rctiming.domain.daytemplate.DayTemplateBody;
import dev.monkeypatch.rctiming.domain.daytemplate.DayTemplateRepository;
import dev.monkeypatch.rctiming.domain.daytemplate.DayTemplateService;
import dev.monkeypatch.rctiming.domain.racehub.RaceHubDayTemplateLinkService;
import dev.monkeypatch.rctiming.domain.user.Role;
import dev.monkeypatch.rctiming.domain.user.User;
import dev.monkeypatch.rctiming.domain.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Linking a RaceHub race format to a day template, with RaceHub not configured at all (#871). */
class RaceHubDayTemplateLinkIT extends AbstractIntegrationTest {


    @Autowired RaceHubDayTemplateLinkService links;
    @Autowired DayTemplateRepository templates;
    @Autowired UserRepository userRepository;
    private Actor ACTOR;
    @Autowired DayTemplateService templateService;

    @BeforeEach
    void anOfficial() {
        // The audit rows point at a real user
        User user = new User();
        user.setEmail("template-" + UUID.randomUUID() + "@test.com");
        user.setPasswordHash("x");
        user.setFirstName("Staff");
        user.setLastName("User");
        user.setRoles(Set.of(Role.ADMIN));
        user.setCreatedAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        ACTOR = Actor.official(userRepository.save(user).getId());
    }

    @Test
    void aLinkIsMadeReplacedAndRemovedWithoutAskingRaceHub() {
        long first = newTemplate();
        long second = newTemplate();
        String format = "fmt-" + UUID.randomUUID();

        links.link(ACTOR, format, first);
        assertThat(links.list()).containsEntry(format, first);

        links.link(ACTOR, " " + format + " ", second);
        assertThat(links.list()).containsEntry(format, second);

        links.unlink(ACTOR, format);
        assertThat(links.list()).doesNotContainKey(format);
    }

    @Test
    void aLinkToAnUnknownTemplateOrBlankFormatIsRefused() {
        assertThatThrownBy(() -> links.link(ACTOR, "fmt-x", 999_999L)).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> links.link(ACTOR, "  ", newTemplate())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deletingATemplateRemovesItsLinks() {
        long id = newTemplate();
        String format = "fmt-" + UUID.randomUUID();
        links.link(ACTOR, format, id);

        templateService.delete(ACTOR, id);

        assertThat(links.list()).doesNotContainKey(format);
    }

    private long newTemplate() {
        DayTemplate t = new DayTemplate();
        t.setName("Linked " + UUID.randomUUID());
        t.setBody(new DayTemplateBody(List.of()));
        return templates.save(t).getId();
    }
}
