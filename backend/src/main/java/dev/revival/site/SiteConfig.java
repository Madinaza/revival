package dev.revival.site;

import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.*;

/** Serves the built site from a folder, for hosts that run a single container. With Docker Compose nginx does this instead. */
@Configuration
@ConditionalOnExpression("!'${revival.site-dir}'.isEmpty()")
class SiteConfig implements WebMvcConfigurer {
    private final String dir;

    SiteConfig(@org.springframework.beans.factory.annotation.Value("${revival.site-dir}") String dir) {
        this.dir = "file:" + (dir.endsWith("/") ? dir : dir + "/");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry r) {
        r.addResourceHandler("/assets/**").addResourceLocations(dir + "assets/").setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).immutable());
        r.addResourceHandler("/**").addResourceLocations(dir).setCacheControl(CacheControl.maxAge(Duration.ofMinutes(10)));
    }

    @Override
    public void addViewControllers(ViewControllerRegistry r) {
        r.addViewController("/").setViewName("forward:/index.html");
        r.addRedirectViewController("/admin", "/admin.html");
    }
}
