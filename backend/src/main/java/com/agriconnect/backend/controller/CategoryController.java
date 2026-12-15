package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.CategoryResponse;
import com.agriconnect.backend.service.CategoryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// Public: anyone can see the active categories (no login needed).
@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    public List<CategoryResponse> listActive() {
        return categoryService.listActive();
    }
}