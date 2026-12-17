package edu.harvard.iq.dataverse.filter;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

class SecurityHeadersFilterTest {

    @Test
    void appliesNosniffToApplicationResponses() throws Exception {
        SecurityHeadersFilter sut = new SecurityHeadersFilter();
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        sut.doFilter(request, response, chain);

        verify(response).setHeader("X-Content-Type-Options", "nosniff");
        verify(chain).doFilter(request, response);
    }

    @Test
    void appliesToAllApplicationDispatches() {
        WebFilter mapping = SecurityHeadersFilter.class.getAnnotation(WebFilter.class);

        assertArrayEquals(new String[] {"/*"}, mapping.value());
        assertArrayEquals(new DispatcherType[] {
                DispatcherType.REQUEST,
                DispatcherType.FORWARD,
                DispatcherType.ERROR,
                DispatcherType.ASYNC
        }, mapping.dispatcherTypes());
    }
}
