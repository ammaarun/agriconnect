package com.agriconnect.backend.controller;

import com.agriconnect.backend.dto.PageResponse;
import com.agriconnect.backend.dto.ReviewResponse;
import com.agriconnect.backend.dto.UpdateReviewVisibilityRequest;
import com.agriconnect.backend.enums.ReviewStatus;
import com.agriconnect.backend.service.ReviewService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Only users with the ADMIN role reach /api/admin/** (see SecurityConfig).
@RestController
@RequestMapping("/api/admin/reviews")
public class AdminReviewController {

    private final ReviewService reviewService;

    public AdminReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping
    public PageResponse<ReviewResponse> list(
            @RequestParam(required = false) ReviewStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reviewService.listAdminReviews(status, page, size);
    }

    @PatchMapping("/{id}/visibility")
    public ReviewResponse updateVisibility(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateReviewVisibilityRequest request) {
        return reviewService.updateVisibility(id, request.status());
    }
}
