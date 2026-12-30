package com.polezhaiev.avtodiva.dto.user;

import com.polezhaiev.avtodiva.model.auth.RoleName;
import com.polezhaiev.avtodiva.validation.ValidPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;
import lombok.Data;

@Data
public class CreateUserRequestDto {
    @NotBlank
    @Email
    @Size(max = 255)
    private String email;

    /** Temporary: the employee changes it via PUT /api/users/me/password. */
    @ValidPassword
    private String password;

    @NotEmpty
    private Set<RoleName> roles;
}
