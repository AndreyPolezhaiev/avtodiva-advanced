package com.polezhaiev.avtodiva.config;

import com.polezhaiev.avtodiva.security.TenantContext;
import java.util.Map;
import org.hibernate.cfg.MultiTenancySettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.stereotype.Component;

/** Tells Hibernate which school the entities with {@code @TenantId} are filtered by and saved to. */
@Component
public class TenantIdentifierResolver implements CurrentTenantIdentifierResolver<Long>, HibernatePropertiesCustomizer {
    /**
     * Hibernate can't open a session without a tenant, but login, registration and application startup have none.
     * No school has this id, so such sessions see no school data and can't insert any (foreign key to schools).
     */
    static final Long NO_SCHOOL = -1L;

    @Override
    public Long resolveCurrentTenantIdentifier() {
        Long schoolId = TenantContext.getSchoolId();
        return schoolId != null ? schoolId : NO_SCHOOL;
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return true;
    }

    @Override
    public void customize(Map<String, Object> hibernateProperties) {
        hibernateProperties.put(MultiTenancySettings.MULTI_TENANT_IDENTIFIER_RESOLVER, this);
    }
}
