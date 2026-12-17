package com.peertutoring.util;

import com.peertutoring.exception.BadRequestException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

/**
 * Validates client-supplied {@link Pageable} sort properties against an explicit allowlist
 * so invalid or private entity fields are rejected cleanly with HTTP 400.
 */
public final class SortUtils {

    private SortUtils() {
    }

    public static void validateSortFields(Pageable pageable, Set<String> allowedFields) {
        if (pageable == null || pageable.getSort().isUnsorted()) {
            return;
        }
        for (Sort.Order order : pageable.getSort()) {
            if (!allowedFields.contains(order.getProperty())) {
                throw new BadRequestException(
                        "Unsupported sort field: '" + order.getProperty() + "'. Allowed fields: " + allowedFields
                );
            }
        }
    }
}
