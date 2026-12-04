package com.manageros.core.common.api;

import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public final class Paging {

    public static final int MAX_PAGE_SIZE = 200;

    private Paging() {
    }

    public static Pageable of(int page, int size, String sort, Set<String> allowedSortFields, Sort defaultSort) {
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        int safePage = Math.max(0, page);
        Sort resolved = defaultSort;
        if (sort != null && !sort.isBlank()) {
            String[] parts = sort.split(",");
            String field = parts[0].trim();
            if (!allowedSortFields.contains(field)) {
                throw new com.manageros.core.common.error.BadRequestException("invalid-sort", "Unsupported sort field: " + field);
            }
            Sort.Direction direction = parts.length > 1 && "asc".equalsIgnoreCase(parts[1].trim())
                    ? Sort.Direction.ASC : Sort.Direction.DESC;
            resolved = Sort.by(direction, field);
        }
        return PageRequest.of(safePage, safeSize, resolved);
    }
}
