package dev.monkeypatch.rctiming.security;

import dev.monkeypatch.rctiming.practice.PracticeTimingHub;
import dev.monkeypatch.rctiming.timing.LiveTimingHub;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the STOMP topics to {@code docs/stomp-contract.md} (#1052). It calls every {@code broadcast*} method of the two
 * hubs against a mock template and compares the destinations it sends to with the topics in the document, and checks
 * each topic's audience against {@link WebSocketJwtChannelInterceptor#ANONYMOUS_TOPICS}. A topic added, renamed or
 * opened to a different audience without the document changing fails here. It changes no production code and sends
 * nothing: payloads are not compared, only where they go and who may read them.
 */
class StompContractTest {

    private static final Path DOC = Path.of("..", "docs", "stomp-contract.md");
    private static final Pattern ROW = Pattern.compile("^\\| `([^`]+)` \\| (anonymous|officials) \\|");

    /** The topics in the document, with ids filled in as 1, mapped to whether an anonymous client may read them. */
    private static Map<String, Boolean> documented() throws Exception {
        Map<String, Boolean> topics = new TreeMap<>();
        String prefix = "";
        for (String line : Files.readAllLines(DOC)) {
            if (line.startsWith("## Race topics")) {
                prefix = "/topic/race/1/";
            } else if (line.startsWith("## Event topics")) {
                prefix = "/topic/event/1/";
            } else if (line.startsWith("## Practice topics")) {
                prefix = "/topic/practice/1/";
            } else if (line.startsWith("## System topics")) {
                prefix = "";
            }
            Matcher m = ROW.matcher(line);
            if (m.find()) {
                topics.put(prefix + m.group(1), m.group(2).equals("anonymous"));
            }
        }
        return topics;
    }

    /** Every destination the hubs send to, found by calling each public broadcast method with placeholder arguments. */
    private static Set<String> sent() throws Exception {
        SimpMessagingTemplate template = Mockito.mock(SimpMessagingTemplate.class);
        for (Object hub : List.of(new LiveTimingHub(template), new PracticeTimingHub(template))) {
            for (Method method : hub.getClass().getDeclaredMethods()) {
                if (Modifier.isPublic(method.getModifiers()) && method.getName().startsWith("broadcast")) {
                    method.invoke(hub, placeholders(method.getParameterTypes()));
                }
            }
        }
        Set<String> destinations = new TreeSet<>();
        Mockito.mockingDetails(template).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("convertAndSend"))
                .forEach(i -> destinations.add((String) i.getArgument(0)));
        return destinations;
    }

    private static Object[] placeholders(Class<?>[] types) {
        List<Object> args = new ArrayList<>();
        for (Class<?> type : types) {
            Object value = null;
            if (type == long.class || type == Long.class) {
                value = 1L;
            } else if (type == int.class) {
                value = 1;
            } else if (type == boolean.class) {
                value = true;
            } else if (type == String.class) {
                value = "1";
            } else if (type == List.class) {
                value = List.of();
            } else if (type == Set.class) {
                value = Set.of();
            } else if (type.isEnum()) {
                value = type.getEnumConstants()[0];
            }
            args.add(value);
        }
        return args.toArray();
    }

    @Test
    void everyTopicTheHubsSendToIsDocumentedAndEveryDocumentedTopicIsSent() throws Exception {
        assertThat(documented().keySet()).containsExactlyInAnyOrderElementsOf(sent());
    }

    @Test
    void theDocumentedAudienceOfEachTopicIsWhatTheInterceptorEnforces() throws Exception {
        documented().forEach((topic, anonymous) -> assertThat(
                WebSocketJwtChannelInterceptor.ANONYMOUS_TOPICS.matcher(topic).matches())
                .as(topic).isEqualTo(anonymous));
    }

    @Test
    void aTopicNobodyDocumentedIsClosedToAnonymousClients() {
        for (String topic : List.of("/topic/race/1/anything-new", "/topic/event/1/anything-new",
                "/topic/practice/1/timing", "/topic/system/decoder-status", "/topic/race/1/audio/extra")) {
            assertThat(WebSocketJwtChannelInterceptor.ANONYMOUS_TOPICS.matcher(topic).matches()).as(topic).isFalse();
        }
    }

    @Test
    void onlyTheTwoHubsSendToTopics() throws Exception {
        Path root = Path.of("..", "app", "src", "main", "java");
        List<String> senders;
        try (var files = Files.walk(root)) {
            senders = files.filter(f -> f.toString().endsWith(".java")).filter(f -> {
                try {
                    String text = Files.readString(f);
                    return text.contains("SimpMessagingTemplate") || text.contains("SimpMessageSendingOperations");
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }).map(f -> f.getFileName().toString()).sorted().toList();
        }
        assertThat(senders).as("a new sender must go through LiveTimingHub or PracticeTimingHub and be documented")
                .containsExactly("LiveTimingHub.java", "PracticeTimingHub.java");
    }

    @Test
    void theAudioTopicStaysForOfficialsAndIsDocumented() throws Exception {
        // The announcer's browser plays what this topic carries; it must keep existing under this name
        assertThat(documented()).containsEntry("/topic/race/1/audio", false);
        assertThat(sent()).contains("/topic/race/1/audio");
    }
}
