package com.agriconnect.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterFarmerRequest(

        @NotBlank(message = "Full name is required")
        @Size(max = 150, message = "Full name must be at most 150 characters")
        String fullName,

        @NotBlank(message = "Email is required")
        @Email(message = "Enter a valid email address")
        @Size(max = 255, message = "Email must be at most 255 characters")
        String email,

        @NotBlank(message = "Password is required")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,72}$",
                message = "Password must be 8-72 characters and contain at least one letter and one digit")
        String password,

        @NotBlank(message = "Phone number is required")
        @Pattern(regexp = "^[6-9][0-9]{9}$",
                message = "Enter a valid 10-digit mobile number")
        String phone,

        @NotBlank(message = "Farm name is required")
        @Size(max = 150, message = "Farm name must be at most 150 characters")
        String farmName,

        @Size(max = 2000, message = "Farm description must be at most 2000 characters")
        String farmDescription,

        @Size(max = 255, message = "Address must be at most 255 characters")
        String addressLine,

        @NotBlank(message = "City or village is required")
        @Size(max = 100, message = "City must be at most 100 characters")
        String city,

        @Size(max = 100, message = "District must be at most 100 characters")
        String district,

        @NotBlank(message = "State is required")
        @Size(max = 100, message = "State must be at most 100 characters")
        String state,

        @Pattern(regexp = "^[1-9][0-9]{5}$", message = "Enter a valid 6-digit pincode")
        String pincode
) {
}