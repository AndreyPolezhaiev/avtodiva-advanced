package com.polezhaiev.avtodiva.mapper;

import com.polezhaiev.avtodiva.config.MapperConfig;
import com.polezhaiev.avtodiva.dto.user.UserResponseDto;
import com.polezhaiev.avtodiva.model.auth.Role;
import com.polezhaiev.avtodiva.dto.role.RoleResponseDto;
import com.polezhaiev.avtodiva.model.auth.User;
import org.mapstruct.Mapper;

@Mapper(config = MapperConfig.class)
public interface UserMapper {
    UserResponseDto toResponseDto(User user);

    default RoleResponseDto toRoleResponseDto(Role role) {
        if (role == null) {
            return null;
        }
        return new RoleResponseDto(role.getId(), role.getName());
    }
}
