package com.polezhaiev.avtodiva.tenant;

import com.polezhaiev.avtodiva.security.JwtAuthenticationFilter;
import com.polezhaiev.avtodiva.security.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The school lives in a ThreadLocal, so it must never outlive the request. */
class TenantContextIntegrationTest extends AbstractTenantIntegrationTest {

    @Autowired
    private JwtAuthenticationFilter filter;

    @AfterEach
    void clear() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    private void filter(String token, FilterChain chain) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (token != null) {
            request.addHeader("Authorization", bearer(token));
        }
        filter.doFilter(request, new MockHttpServletResponse(), chain);
    }

    private Long schoolDuringRequest(String token) throws Exception {
        AtomicReference<Long> school = new AtomicReference<>();
        filter(token, (request, response) -> school.set(TenantContext.getSchoolId()));
        assertThat(TenantContext.getSchoolId()).isNull();
        return school.get();
    }

    @Test
    void school_isSetOnlyDuringRequest() throws Exception {
        assertThat(schoolDuringRequest(a.token())).isEqualTo(a.id());
        assertThat(schoolDuringRequest(b.token())).isEqualTo(b.id());
        assertThat(schoolDuringRequest(null)).isNull();
        assertThat(schoolDuringRequest("not-a-token")).isNull();
    }

    @Test
    void school_isClearedWhenRequestFails() {
        assertThatThrownBy(() -> filter(a.token(), (request, response) -> {
            assertThat(TenantContext.getSchoolId()).isEqualTo(a.id());
            throw new ServletException("boom");
        })).hasMessage("boom");

        assertThat(TenantContext.getSchoolId()).isNull();
    }

    @Test
    void school_isTakenFromDbAndNotFromToken() throws Exception {
        jdbcTemplate.update("UPDATE users SET school_id = ? WHERE id = ?", b.id(), a.adminId());

        assertThat(schoolDuringRequest(a.token())).isEqualTo(b.id());
    }

    @Test
    void context_isEmptyAfterRealRequests() throws Exception {
        call(a.token(), HttpMethod.GET, "/api/cars/all", null).andExpect(status().isOk());
        assertThat(TenantContext.getSchoolId()).isNull();

        call(a.token(), HttpMethod.GET, "/api/cars/" + b.car(), null).andExpect(status().isNotFound());
        assertThat(TenantContext.getSchoolId()).isNull();

        call(null, HttpMethod.GET, "/api/cars/all", null).andExpect(status().isUnauthorized());
        assertThat(TenantContext.getSchoolId()).isNull();
    }
}
