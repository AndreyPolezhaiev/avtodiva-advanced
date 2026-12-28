package com.polezhaiev.avtodiva.security;

/**
 * School of the user whose request is processed by the current thread.
 * Set by {@link JwtAuthenticationFilter} and always cleared by it after the request.
 */
public final class TenantContext {
    private static final ThreadLocal<Long> SCHOOL_ID = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void setSchoolId(Long schoolId) {
        SCHOOL_ID.set(schoolId);
    }

    /** Null if there is no authenticated user. */
    public static Long getSchoolId() {
        return SCHOOL_ID.get();
    }

    /** For queries that filter by school explicitly: without a school they must fail, not return everything. */
    public static Long getRequiredSchoolId() {
        Long schoolId = SCHOOL_ID.get();
        if (schoolId == null) {
            throw new IllegalStateException("No current school: the code is called outside of an authenticated request");
        }
        return schoolId;
    }

    public static void clear() {
        SCHOOL_ID.remove();
    }
}
