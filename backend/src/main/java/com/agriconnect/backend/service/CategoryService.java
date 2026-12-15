package com.agriconnect.backend.service;

import com.agriconnect.backend.dto.CategoryResponse;
import com.agriconnect.backend.dto.CreateCategoryRequest;
import com.agriconnect.backend.dto.UpdateCategoryRequest;

import java.util.List;
import java.util.UUID;

public interface CategoryService {

    List<CategoryResponse> listActive();

    List<CategoryResponse> listAll();

    CategoryResponse create(CreateCategoryRequest request);

    CategoryResponse update(UUID id, UpdateCategoryRequest request);
}