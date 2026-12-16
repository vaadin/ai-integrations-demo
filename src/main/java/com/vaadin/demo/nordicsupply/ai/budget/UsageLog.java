package com.vaadin.demo.nordicsupply.ai.budget;

import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.util.LogbackMDCAdapter;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.TimeBasedRollingPolicy;
import ch.qos.logback.core.status.Status;
import ch.qos.logback.core.status.StatusListener;
import com.vaadin.flow.component.ai.common.AiAttachment;
import com.vaadin.flow.component.ai.orchestrator.ResponseListener.ResponseEvent;
import com.vaadin.flow.component.ai.provider.ResponseMetadata;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.helpers.NOPLogger;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Records how users use the public demo, so that the team can analyse it later without access to the running
 * application. Writes one JSON event per line to one file per day, such as {@code usage-2026-10-20.jsonl}, in the
 * directory from the {@code app.usage.dir} property. When the property is empty, as on a developer machine, nothing is
 * written. A file is deleted after {@value #DAYS_KEPT} days. The help texts of the Dashboard and the Claims view tell
 * users this.
 * <p>
 * The usage log is separate from the application log. It is also not stored in the database, because the database is
 * reset when the application restarts.
 * <p>
 * Spring Boot's structured logging writes the lines in the Logstash format. Every event has the standard Logstash
 * fields, with its time in {@code @timestamp}. {@code message} is always {@code null}. The type of the event is in the
 * field {@code event}. The other fields depend on the event type:
 * <ul>
 * <li>{@code visit}: a session started. Fields: {@code visit}.
 * <li>{@code view}: the user opened a view. Fields: {@code visit} and {@code view}, the route of the view.
 * <li>{@code turn}: an AI request ended. Fields: {@code visit}, {@code feature}, {@code prompt}, {@code attachments},
 *     {@code outcome}, {@code finish_reason}, {@code input_tokens}, {@code output_tokens}, {@code duration_ms},
 *     {@code model}, {@code error_class} and {@code error_message}. The two error fields are {@code null} unless the
 *     request failed. {@code outcome} is {@code answered}, {@code failed}, {@code abandoned} (the request was never
 *     sent to the model) or {@code let go} (the request was still open at the budget's deadline). If the response of a
 *     {@code let go} request arrives later, it is a second event with the outcome {@code answered late} or
 *     {@code failed late}.
 * <li>{@code refusal}: a request was rejected before it reached the model. Fields: {@code visit}, {@code feature},
 *     {@code prompt}, {@code attachments} and {@code cap}, the name of the property under {@code app.ai} whose limit
 *     rejected the request.
 * </ul>
 * {@code visit} is the random id of the session's {@code Visit}, not the id of the HTTP session. It separates the
 * sessions but does not identify the user. The client IP address that the budget counts by is never written.
 * {@code feature} is {@code insights} or {@code claims}. The prompt of a {@code turn} event is written in full. The
 * prompt of a rejected request is cut to 500 characters, as in the activity log. With the default limits this only cuts
 * a question that was rejected for its length. An attachment is written as its {@code name} and its size in
 * {@code bytes}, never its content.
 */
@Component
public class UsageLog {

    /** The number of days after which a daily file is deleted. */
    public static final int DAYS_KEPT = 90;

    /**
     * The maximum length of a rejected prompt in the usage log, in characters. The activity log uses the same length,
     * and it is also the default {@code maxQuestionLength}.
     */
    static final int KEPT_OF_A_REFUSED_PROMPT = 500;

    private static final Logger LOG = LoggerFactory.getLogger(UsageLog.class);

    /** Writes the events to the daily file. Discards them when no directory is configured. */
    private final Logger events;

    /**
     * The Logback context that writes the files, separate from the application's logging. {@code null} when no
     * directory is configured.
     */
    private final LoggerContext files;

    /** The name of the model from {@code spring.ai.openai.chat.model}. All AI requests use it. */
    private final String model;

    /**
     * @param dir the directory for the files. An empty value turns the usage log off.
     * @param model the name of the model that all AI requests use
     * @param environment the Spring environment, from which the JSON encoder reads the structured logging settings
     */
    public UsageLog(
            @Value("${app.usage.dir:}") String dir,
            @Value("${spring.ai.openai.chat.model}") String model,
            Environment environment) {
        this.model = model;
        if (dir == null || dir.isBlank()) {
            files = null;
            events = NOPLogger.NOP_LOGGER;
        } else {
            files = new LoggerContext();
            events = writingTo(Path.of(dir), files, environment);
        }
    }

    /**
     * Creates a logger in its own Logback context. This way no event reaches the application log, and the logging
     * configuration of the application does not change what is written here. The logger starts a new file every day,
     * named by the date. It deletes files older than {@link #DAYS_KEPT} days when it starts and each time it starts a
     * new file.
     * <p>
     * Throws an exception when it cannot write to the directory, which stops the application start. A later write
     * error, such as a full disk, only causes a warning in the application log.
     */
    private static Logger writingTo(Path dir, LoggerContext context, Environment environment) {
        // Spring Boot and SLF4J set these two objects on the application's context, and this context needs them too.
        // StructuredLogEncoder reads the Spring environment, and Logback reads the context's MDC for every event.
        // Nothing here writes to the MDC.
        context.putObject(Environment.class.getName(), environment);
        context.setMDCAdapter(new LogbackMDCAdapter());
        // Logback reports an error only inside the context where it happened, so pass errors on to the application log.
        StatusListener failures = status -> {
            if (status.getLevel() == Status.ERROR) {
                LOG.warn("The usage log failed: {}", status.getMessage(), status.getThrowable());
            }
        };
        context.getStatusManager().add(failures);
        var appender = new RollingFileAppender<ILoggingEvent>();
        appender.setContext(context);
        appender.setName("usage");
        var days = new TimeBasedRollingPolicy<ILoggingEvent>();
        days.setContext(context);
        days.setParent(appender);
        days.setFileNamePattern(
                dir.toAbsolutePath().resolve("usage-%d{yyyy-MM-dd}.jsonl").toString());
        days.setMaxHistory(DAYS_KEPT);
        days.setCleanHistoryOnStart(true);
        days.start();
        var json = new StructuredLogEncoder();
        json.setContext(context);
        json.setFormat("logstash");
        json.start();
        appender.setRollingPolicy(days);
        appender.setEncoder(json);
        appender.start();
        if (!appender.isStarted()) {
            var error = context.getStatusManager().getCopyOfStatusList().stream()
                    .filter(status -> status.getLevel() == Status.ERROR)
                    .findFirst();
            context.stop();
            throw new IllegalStateException(
                    "The usage log cannot write to " + dir
                            + error.map(status -> ": " + status.getMessage()).orElse(""),
                    error.map(Status::getThrowable).orElse(null));
        }
        var logger = context.getLogger("usage");
        logger.addAppender(appender);
        return logger;
    }

    /**
     * Records that a session started.
     *
     * @param visit the session id, from {@code Visit}
     */
    public void visitStarted(UUID visit) {
        event("visit", visit).log();
    }

    /**
     * Records that the user opened a view.
     *
     * @param visit the session id, from {@code Visit}
     * @param view the route of the view
     */
    public void viewOpened(UUID visit, String view) {
        event("view", visit).addKeyValue("view", view).log();
    }

    /**
     * Records that an AI request ended.
     *
     * @param request the request that ended
     * @param outcome the outcome that {@link AiBudget} determined, such as {@code answered} or {@code let go}
     * @param ended the response event, or {@code null} for a request that was abandoned or passed the deadline
     * @param took the time since the budget allowed the request
     */
    void turnEnded(Request request, String outcome, ResponseEvent ended, Duration took) {
        var metadata = Optional.ofNullable(ended).flatMap(ResponseEvent::getMetadata);
        var tokens = metadata.map(ResponseMetadata::tokenUsage);
        var error = Optional.ofNullable(ended).flatMap(ResponseEvent::getError);
        about("turn", request, request.prompt())
                .addKeyValue("outcome", outcome)
                .addKeyValue(
                        "finish_reason",
                        metadata.map(ResponseMetadata::finishReason).orElse(null))
                .addKeyValue(
                        "input_tokens",
                        tokens.map(ResponseMetadata.TokenUsage::inputTokens).orElse(null))
                .addKeyValue(
                        "output_tokens",
                        tokens.map(ResponseMetadata.TokenUsage::outputTokens).orElse(null))
                .addKeyValue("duration_ms", took.toMillis())
                .addKeyValue("model", model)
                .addKeyValue(
                        "error_class", error.map(e -> e.getClass().getName()).orElse(null))
                .addKeyValue("error_message", error.map(Throwable::getMessage).orElse(null))
                .log();
    }

    /**
     * Records a request that was rejected before it reached the model.
     *
     * @param request the rejected request
     * @param cap the limit that rejected it, as the name of its property under {@code app.ai}
     */
    void refused(Request request, String cap) {
        about("refusal", request, kept(request.prompt()))
                .addKeyValue("cap", cap)
                .log();
    }

    /**
     * Starts an event about a request, with the fields {@code feature}, {@code prompt} and {@code attachments}. Writes
     * only the name and size of an attachment.
     */
    private LoggingEventBuilder about(String kind, Request request, String prompt) {
        return event(kind, request.caller().visit())
                .addKeyValue("feature", request.feature())
                .addKeyValue("prompt", prompt)
                .addKeyValue(
                        "attachments",
                        request.attachments().stream().map(UsageLog::named).toList());
    }

    /** Starts an event with the two fields that every event has: {@code event} and {@code visit}. */
    private LoggingEventBuilder event(String kind, UUID visit) {
        return events.atInfo().addKeyValue("event", kind).addKeyValue("visit", visit);
    }

    /** Returns the name and size of an attachment as a JSON object. The content is never written. */
    private static Map<String, Object> named(AiAttachment attachment) {
        var named = new LinkedHashMap<String, Object>();
        named.put("name", attachment.name());
        named.put("bytes", attachment.data().length);
        return named;
    }

    /**
     * Cuts a rejected prompt to its first {@value #KEPT_OF_A_REFUSED_PROMPT} characters and adds an ellipsis. Counts
     * code points, so that a surrogate pair is not split.
     */
    private static String kept(String prompt) {
        if (prompt == null || prompt.codePointCount(0, prompt.length()) <= KEPT_OF_A_REFUSED_PROMPT) {
            return prompt;
        }
        return prompt.substring(0, prompt.offsetByCodePoints(0, KEPT_OF_A_REFUSED_PROMPT)) + "…";
    }

    /** Closes the current file when the application stops. Also waits until Logback has finished deleting old files. */
    @PreDestroy
    public void close() {
        if (files != null) {
            files.stop();
        }
    }
}
