package dev.monkeypatch.rctiming.api.boards;

import dev.monkeypatch.rctiming.practice.dto.PublicPracticeDto;
import dev.monkeypatch.rctiming.practice.PublicPracticeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Open practice times for drivers' phones (the {@code publicPractice} experiment), under {@code /api/v1/boards}, which
 * is open to anyone on the venue network. Read only, and names only: no transponder numbers.
 */
@RestController
@RequestMapping("/api/v1/boards")
public class PublicPracticeController {

    private final PublicPracticeService service;

    public PublicPracticeController(PublicPracticeService service) {
        this.service = service;
    }

    /** The running (or latest) practice table. {@code GET}; 200, or 404 while the experiment is off. */
    @GetMapping("/practice")
    public PublicPracticeDto practice() {
        return service.current();
    }
}
