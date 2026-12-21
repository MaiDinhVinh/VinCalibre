package com.vincalibre.vincalibre.dto.catalog;

import com.vincalibre.vincalibre.model.Category;

public record CategoryResponse(
        Integer categoryId,
        String name,
        String description
) {
    public static CategoryResponse from(Category category) {
        return new CategoryResponse(category.getCategoryId(), category.getName(), category.getDescription());
    }
}
