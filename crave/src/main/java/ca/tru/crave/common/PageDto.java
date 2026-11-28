package ca.tru.crave.common;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** Small, stable JSON shape for paginated lists (NFR 11). */
public record PageDto<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <E, T> PageDto<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageDto<>(page.getContent().stream().map(mapper).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    public static int clampSize(Integer size, int def) {
        if (size == null || size < 1) {
            return def;
        }
        return Math.min(size, 50);
    }
}
