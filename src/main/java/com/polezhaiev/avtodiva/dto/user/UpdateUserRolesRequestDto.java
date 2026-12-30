package com.polezhaiev.avtodiva.dto.user;

import com.polezhaiev.avtodiva.model.auth.RoleName;
import jakarta.validation.constraints.NotNull;
import java.util.Set;

public record UpdateUserRolesRequestDto(@NotNull Set<RoleName> roleNames) {
}
