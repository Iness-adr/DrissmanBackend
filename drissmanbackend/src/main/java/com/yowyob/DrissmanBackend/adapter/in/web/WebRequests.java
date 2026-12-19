package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.out.FileStoragePort.StoredFile;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.Lesson;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.multipart.FilePart;
import reactor.core.publisher.Mono;

/** Conversions HTTP partagées par les contrôleurs. */
final class WebRequests {

    private static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    private static final Pattern ETAG = Pattern.compile("(?:W/)?\"(\\d{1,9})\"");

    private WebRequests() {
    }

    static int version(String ifMatch) {
        Matcher etag = ETAG.matcher(ifMatch.trim());
        if (!etag.matches()) throw invalid("INVALID_IF_MATCH", "If-Match doit reprendre l'ETag reçu.");
        return Integer.parseInt(etag.group(1));
    }

    static ResponseEntity<ApiViews.LessonView> lesson(Lesson lesson) {
        return versioned(ApiViews.LessonView.of(lesson), lesson.version());
    }

    static <T> ResponseEntity<T> versioned(T body, int version) {
        return ResponseEntity.ok().eTag("\"" + version + "\"").body(body);
    }

    /** {@code startsAt}, ou {@code -startsAt} pour l'ordre décroissant. Un tri inconnu est refusé, pas ignoré. */
    static boolean descending(String sort) {
        return switch (sort) {
            case "startsAt" -> false;
            case "-startsAt" -> true;
            default -> throw invalid("INVALID_SORT", "Tri possible : startsAt ou -startsAt.");
        };
    }

    /** Pour des listes courtes par nature (véhicules, personnel d'un site). */
    static <T> Page<T> page(List<T> all, int page, int size) {
        int from = (int) Math.min((long) page * size, all.size());
        return new Page<>(all.subList(from, Math.min(from + size, all.size())), page, size, all.size());
    }

    static Mono<StoredFile> read(FilePart part) {
        MediaType type = part.headers().getContentType();
        return DataBufferUtils.join(part.content(), MAX_FILE_BYTES).map(buffer -> {
            byte[] content = new byte[buffer.readableByteCount()];
            buffer.read(content);
            DataBufferUtils.release(buffer);
            return content;
        }).filter(content -> content.length > 0)
                .switchIfEmpty(Mono.error(() -> invalid("EMPTY_FILE", "Le fichier est vide.")))
                .map(content -> new StoredFile(part.filename(),
                        (type == null ? MediaType.APPLICATION_OCTET_STREAM : type).toString(), content));
    }

    private static DomainException invalid(String code, String message) {
        return new DomainException(DomainException.Kind.INVALID, code, message);
    }
}
