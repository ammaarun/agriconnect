package com.agriconnect.backend.mapper;

import com.agriconnect.backend.dto.CategoryResponse;
import com.agriconnect.backend.entity.Category;
import org.springframework.stereotype.Component;

@Component
public class CategoryMapper {

    public CategoryResponse toResponse(Category category) {
        return new CategoryResponse(
                category.getId(),
                category.getName(),
                category.getSlug(),
                category.getDescription(),
                category.getImageUrl(),
                category.isActive());
    }
}