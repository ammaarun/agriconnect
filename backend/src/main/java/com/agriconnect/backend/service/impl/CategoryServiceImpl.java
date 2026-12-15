package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.dto.CategoryResponse;
import com.agriconnect.backend.dto.CreateCategoryRequest;
import com.agriconnect.backend.dto.UpdateCategoryRequest;
import com.agriconnect.backend.entity.Category;
import com.agriconnect.backend.exception.DuplicateResourceException;
import com.agriconnect.backend.exception.ResourceNotFoundException;
import com.agriconnect.backend.mapper.CategoryMapper;
import com.agriconnect.backend.repository.CategoryRepository;
import com.agriconnect.backend.service.CategoryService;
import com.agriconnect.backend.util.SlugUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final CategoryMapper mapper;

    public CategoryServiceImpl(CategoryRepository categoryRepository, CategoryMapper mapper) {
        this.categoryRepository = categoryRepository;
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryResponse> listActive() {
        return categoryRepository.findByActiveTrueOrderByNameAsc().stream()
                .map(mapper::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryResponse> listAll() {
        return categoryRepository.findAllByOrderByNameAsc().stream()
                .map(mapper::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public CategoryResponse create(CreateCategoryRequest request) {
        String name = request.name().trim();

        if (categoryRepository.existsByNameIgnoreCase(name)) {
            throw new DuplicateResourceException("A category with this name already exists");
        }

        String slug = SlugUtil.toSlug(name);
        if (categoryRepository.existsBySlug(slug)) {
            throw new DuplicateResourceException("A category with a very similar name already exists");
        }

        Category category = new Category();
        category.setName(name);
        category.setSlug(slug);
        category.setDescription(request.description());
        category.setImageUrl(request.imageUrl());
        category.setActive(true);

        return mapper.toResponse(categoryRepository.save(category));
    }

    @Override
    @Transactional
    public CategoryResponse update(UUID id, UpdateCategoryRequest request) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));

        String name = request.name().trim();
        if (categoryRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new DuplicateResourceException("A category with this name already exists");
        }

        // The slug is not changed here: it stays stable so saved links keep working
        category.setName(name);
        category.setDescription(request.description());
        category.setImageUrl(request.imageUrl());
        category.setActive(request.active());

        return mapper.toResponse(categoryRepository.saveAndFlush(category));
    }
}