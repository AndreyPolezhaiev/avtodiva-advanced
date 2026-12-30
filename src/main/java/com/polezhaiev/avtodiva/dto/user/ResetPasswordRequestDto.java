package com.polezhaiev.avtodiva.dto.user;

import com.polezhaiev.avtodiva.validation.ValidPassword;
import lombok.Data;

@Data
public class ResetPasswordRequestDto {
    @ValidPassword
    private String newPassword;
}
