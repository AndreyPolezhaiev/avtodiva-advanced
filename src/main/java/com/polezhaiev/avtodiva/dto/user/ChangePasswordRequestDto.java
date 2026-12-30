package com.polezhaiev.avtodiva.dto.user;

import com.polezhaiev.avtodiva.validation.ValidPassword;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ChangePasswordRequestDto {
    @NotBlank
    private String currentPassword;

    @ValidPassword
    private String newPassword;
}
