package com.polezhaiev.avtodiva.dto.school;

import com.polezhaiev.avtodiva.validation.ValidPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RegisterSchoolRequestDto {
    @NotBlank
    @Size(max = 255)
    private String schoolName;

    @NotNull
    @Pattern(
            regexp = "[a-z0-9-]{3,50}",
            message = "Slug must be 3-50 characters long and contain only lowercase letters a-z, digits and hyphens"
    )
    private String slug;

    /** Of the first administrator of the school. */
    @NotBlank
    @Email
    @Size(max = 255)
    private String email;

    @ValidPassword
    private String password;
}
