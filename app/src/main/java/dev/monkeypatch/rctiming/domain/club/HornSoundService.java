package dev.monkeypatch.rctiming.domain.club;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.infrastructure.storage.ObjectStorageService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Set;

import java.time.Clock;

/**
 * The club's own start and finish horn, tick and lap beep sounds (#278, #281, #299). A club uploads a short
 * sound file to replace a built-in sound, or removes it to go back to the built-in one. The browser tells us how long the sound plays,
 * so race control can wait that long before the spoken line.
 */
@Service
public class HornSoundService {

    /** The sounds a club can replace, as in {@link ClubAudioSettings.HornSounds}. */
    public enum Horn {
        START, FINISH, TICK, LAP_BEEP, FASTER_BEEP, SLOWER_BEEP;

        /**
         * The name in a URL and a file name: {@code start}, {@code finish}, {@code tick}, {@code lap-beep}
         * (on pace), {@code faster-beep} or {@code slower-beep}.
         */
        public String slug() {
            return name().toLowerCase().replace('_', '-');
        }

        /** The sound named in a URL. */
        public static Horn of(String name) {
            for (Horn horn : values()) {
                if (horn.slug().equalsIgnoreCase(name)) {
                    return horn;
                }
            }
            throw new EntityNotFoundException("Unknown horn: " + name
                    + ". Use start, finish, tick, lap-beep, faster-beep or slower-beep");
        }
    }

    static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "audio/mpeg", "audio/mp3", "audio/wav", "audio/x-wav", "audio/wave", "audio/ogg", "application/ogg");
    static final long MAX_BYTES = 1024 * 1024L;
    static final int MIN_MS = 100;
    static final int MAX_MS = 10_000;

    private final ObjectStorageService storage;
    private final ClubProfileService clubProfileService;

    private final Clock clock;

    @Autowired
    public HornSoundService(ObjectStorageService storage, ClubProfileService clubProfileService) {
        this(storage, clubProfileService, Clock.systemUTC());
    }

    HornSoundService(ObjectStorageService storage, ClubProfileService clubProfileService, Clock clock) {
        this.storage = storage;
        this.clubProfileService = clubProfileService;
        this.clock = clock;
    }

    /**
     * Stores the file as the club's {@code horn} sound and returns the settings as saved. {@code durationMs} is how
     * long the browser measured the sound to play, from 100 to 10000.
     *
     * @throws IllegalArgumentException if the file is missing, not MP3, WAV or Ogg, over 1 MB, or the duration is
     *                                  out of range
     */
    public ClubAudioSettings upload(Actor actor, Horn horn, MultipartFile file, int durationMs) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file part is required");
        }
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (!ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new IllegalArgumentException(
                    "Unsupported content type: " + file.getContentType() + ". Allowed: " + ALLOWED_CONTENT_TYPES);
        }
        if (file.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("File too large: max " + MAX_BYTES + " bytes");
        }
        if (durationMs < MIN_MS || durationMs > MAX_MS) {
            throw new IllegalArgumentException("durationMs must be from " + MIN_MS + " to " + MAX_MS);
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("Could not read uploaded file: " + e.getMessage(), e);
        }
        String extension = switch (contentType) {
            case "audio/mpeg", "audio/mp3" -> "mp3";
            case "audio/ogg", "application/ogg" -> "ogg";
            default -> "wav";
        };
        String url = storage.upload("horns/" + horn.slug() + "-" + clock.millis()
                + "." + extension, bytes);
        return change(actor, horn, url, durationMs);
    }

    /** Goes back to the built-in sound. The old file stays in storage, which has no delete; it is at most 1 MB. */
    public ClubAudioSettings remove(Actor actor, Horn horn) {
        return change(actor, horn, null, null);
    }

    private ClubAudioSettings change(Actor actor, Horn horn, String url, Integer ms) {
        return clubProfileService.changeAudioSettings(actor, profile -> {
            ClubAudioSettings s = profile.getAudioSettings();
            ClubAudioSettings.HornSounds sounds = switch (horn) {
                case START -> s.hornSounds().withStart(url, ms);
                case FINISH -> s.hornSounds().withFinish(url, ms);
                case TICK -> s.hornSounds().withTick(url, ms);
                case LAP_BEEP -> s.hornSounds().withLapBeep(url, ms);
                case FASTER_BEEP -> s.hornSounds().withFasterBeep(url, ms);
                case SLOWER_BEEP -> s.hornSounds().withSlowerBeep(url, ms);
            };
            profile.setAudioSettings(s.withHornSounds(sounds));
        }).getAudioSettings();
    }
}
