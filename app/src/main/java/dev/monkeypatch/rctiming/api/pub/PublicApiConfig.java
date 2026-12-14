package dev.monkeypatch.rctiming.api.pub;

import dev.monkeypatch.rctiming.config.PublicApiProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Applies the {@link PublicApiProperties#enabled() public API switch}: while it is off, any GET under
 * {@code /api/v1/public} is refused with a 404 problem detail before it reaches {@link PublicDataController}, so a
 * switched-off API looks like one that does not exist. It runs after the security filter chain, which only opens GET
 * there, so another method from an anonymous caller is 401 as it is for any unknown {@code /api} path. The check is per request on the request thread and reads
 * only the start-up setting.
 */
@Configuration
@EnableConfigurationProperties(PublicApiProperties.class)
public class PublicApiConfig implements WebMvcConfigurer {

    private final PublicApiProperties properties;

    public PublicApiConfig(PublicApiProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request,
                                     HttpServletResponse response, Object handler) {
                if (!properties.enabled()) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "The public data API is switched off");
                }
                return true;
            }
        }).addPathPatterns("/api/v1/public/**");
    }
}
