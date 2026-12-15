package com.agriconnect.backend.util;

import com.agriconnect.backend.exception.BadRequestException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

public final class PaginationUtil {

    public static final int MAX_PAGE_SIZE = 100;

    private PaginationUtil() {
    }

    public static Pageable createPageable(int page, int size, String sortBy, String sortDir,
                                          Set<String> allowedSortFields, String defaultSortField) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        String field = (sortBy == null || sortBy.isBlank()) ? defaultSortField : sortBy.trim();
        if (!allowedSortFields.contains(field)) {
            throw new BadRequestException("Invalid sort field: " + field);
        }

        Sort.Direction direction;
        if (sortDir == null || sortDir.isBlank() || sortDir.equalsIgnoreCase("desc")) {
            direction = Sort.Direction.DESC;
        } else if (sortDir.equalsIgnoreCase("asc")) {
            direction = Sort.Direction.ASC;
        } else {
            throw new BadRequestException("Invalid sort direction: use 'asc' or 'desc'");
        }

        return PageRequest.of(safePage, safeSize, Sort.by(direction, field));
    }
}
