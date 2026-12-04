package com.clinic.cms.common.api;

import java.util.List;
import org.springframework.data.domain.Page;

/** Consistent envelope for every paged list endpoint. Page numbers are zero-based. */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}
